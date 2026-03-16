/**
 *  Clasa pentru gestionarea biletelor
 *
 * @author Buboaca Justin
 * @version Ianuarie 2026
 */


package Teatru.Teatru.controller;

import jakarta.servlet.http.HttpSession;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.stream.Collectors;

@Controller
public class TicketsController {

    private final JdbcTemplate jdbc;

    public TicketsController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // tickets page
    @GetMapping("/tickets")
    public String ticketsPage(@RequestParam int playId,
                              @RequestParam(required = false) String error,
                              @RequestParam(required = false) String info,
                              Model model,
                              HttpSession session) {

        if (!isLoggedIn(session)) return "redirect:/login?error=Please+login+first.";
        if (!hasRole(session, "CUSTOMER")) return "redirect:/login?error=Only+CUSTOMER+can+buy+tickets.";

        addCommon(model, session);

        PlayDetails play = findPlayDetails(playId);
        if (play == null) return "redirect:/?info=Play+not+found.";

        HallGrid grid = findHallGrid(play.hallId);
        model.addAttribute("hallRows", grid.rows);
        model.addAttribute("hallCols", grid.cols);
        model.addAttribute("hallCapacity", grid.capacity);

        model.addAttribute("playId", playId);
        model.addAttribute("playTitle", play.title);
        model.addAttribute("playStart", play.start);
        model.addAttribute("durationMin", play.durationMin);
        model.addAttribute("hallId", play.hallId);
        model.addAttribute("status", play.status);

        model.addAttribute("seats", findSeatsForPlay(playId));

        if (error != null) model.addAttribute("error", decodePlus(error));
        if (info != null) model.addAttribute("info", decodePlus(info));

        return "tickets";
    }

    // multiple seats per customer
    @PostMapping("/tickets/buy")
    @Transactional
    public String buyTickets(@RequestParam int playId,
                             @RequestParam String seatIds,
                             HttpSession session) {

        if (!isLoggedIn(session)) return "redirect:/login?error=Please+login+first.";
        if (!hasRole(session, "CUSTOMER"))
            return "redirect:/tickets?playId=" + playId + "&error=Only+CUSTOMER+can+buy+tickets.";

        int customerId = (int) session.getAttribute("personId");

        if (seatIds == null || seatIds.isBlank())
            return "redirect:/tickets?playId=" + playId + "&error=No+seats+selected.";

        List<Integer> ids = Arrays.stream(seatIds.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(Integer::parseInt)
                .distinct()
                .collect(Collectors.toList());

        if (ids.isEmpty())
            return "redirect:/tickets?playId=" + playId + "&error=No+seats+selected.";

        Integer hallId = jdbc.queryForObject("SELECT IDhall FROM Plays WHERE IDplays = ?", Integer.class, playId);
        if (hallId == null) return "redirect:/?info=Play+not+found.";

        List<SeatRow> seats = fetchSeatsByIds(ids);
        if (seats.size() != ids.size())
            return "redirect:/tickets?playId=" + playId + "&error=Invalid+seat+selection.";

        for (SeatRow s : seats) {
            if (s.hallId != hallId)
                return "redirect:/tickets?playId=" + playId + "&error=Some+seats+are+not+in+this+hall.";
        }

        List<Integer> takenSeatNumbers = findTakenSeatNumbers(playId, ids);
        if (!takenSeatNumbers.isEmpty()) {
            String msg = takenSeatNumbers.stream().sorted()
                    .map(String::valueOf)
                    .collect(Collectors.joining(","));
            return "redirect:/tickets?playId=" + playId + "&error=Some+seats+are+already+taken:+"
                    + msg.replace(" ", "+");
        }

        int created = 0;

        for (SeatRow s : seats) {
            int updated = jdbc.update("""
                UPDATE Tickets
                SET IDCustomer = ?,
                    status = 'PAID',
                    discount = 0.0,
                    oldSeatNumber = ?
                WHERE IDplay = ?
                  AND IDseat = ?
                  AND status IN ('CANCELED','CANCELLED')
            """, customerId, s.seatNumber, playId, s.seatId);

            if (updated > 0) {
                created++;
                continue;
            }

            jdbc.update("""
                INSERT INTO Tickets (IDplay, IDseat, IDCustomer, status, discount, oldSeatNumber)
                VALUES (?, ?, ?, 'PAID', 0.0, ?)
            """, playId, s.seatId, customerId, s.seatNumber);

            created++;
        }

        // update customer stats
        jdbc.update(
                "UPDATE Customers SET totalTicketsBought = COALESCE(totalTicketsBought,0) + ? WHERE IDperson = ?",
                created, customerId
        );
        jdbc.update(
                "UPDATE Customers SET loyaltyPoints = COALESCE(loyaltyPoints,0) + ? WHERE IDperson = ?",
                created * 10, customerId
        );

        return "redirect:/tickets?playId=" + playId + "&info=Bought+" + created + "+ticket(s).";
    }

    // bought ticket s of a customer
    @GetMapping("/my-tickets")
    public String myTickets(Model model, HttpSession session) {
        if (!isLoggedIn(session)) return "redirect:/login?error=Please+login+first.";

        addCommon(model, session);

        if (!hasRole(session, "CUSTOMER")) {
            model.addAttribute("error", "Only CUSTOMER accounts have tickets.");
            model.addAttribute("tickets", List.of());
            return "my-tickets";
        }

        int customerId = (int) session.getAttribute("personId");
        model.addAttribute("tickets", findTicketsForCustomer(customerId));
        return "my-tickets";
    }

    // customer cancels one ticket
    @PostMapping("/my-tickets/cancel")
    @Transactional
    public String cancelMyTicket(@RequestParam int ticketId, HttpSession session) {

        if (!isLoggedIn(session)) return "redirect:/login?error=Please+login+first.";
        if (!hasRole(session, "CUSTOMER")) return "redirect:/my-tickets?error=Only+CUSTOMER+can+cancel+tickets.";

        int customerId = (int) session.getAttribute("personId");

        Integer ok = jdbc.queryForObject("""
            SELECT COUNT(*)
            FROM Tickets
            WHERE IDticket = ?
              AND IDCustomer = ?
              AND status NOT IN ('CANCELED','CANCELLED')
        """, Integer.class, ticketId, customerId);

        if (ok == null || ok == 0) {
            return "redirect:/my-tickets?error=Ticket+not+found+or+already+cancelled.";
        }

        jdbc.update("""
            UPDATE Tickets
            SET status = 'CANCELLED'
            WHERE IDticket = ?
              AND IDCustomer = ?
        """, ticketId, customerId);

        return "redirect:/my-tickets?info=Ticket+cancelled.";
    }

    // navbar values
    private void addCommon(Model model, HttpSession session) {
        boolean loggedIn = session.getAttribute("personId") != null;
        model.addAttribute("loggedIn", loggedIn);
        model.addAttribute("accountType", session.getAttribute("accountType"));
        model.addAttribute("accountName", session.getAttribute("accountName"));
    }

    // check login
    private boolean isLoggedIn(HttpSession session) {
        return session.getAttribute("personId") != null;
    }

    // check account type
    private boolean hasRole(HttpSession session, String role) {
        Object r = session.getAttribute("accountType");
        return r != null && role.equals(r.toString());
    }

    private String decodePlus(String s) {
        return s.replace('+', ' ');
    }

    // play info from db
    private PlayDetails findPlayDetails(int playId) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
            SELECT IDplays, IDhall, title, start, durationMin, status
            FROM Plays
            WHERE IDplays = ?
        """, playId);

        if (rows.isEmpty()) return null;

        Map<String, Object> r = rows.get(0);
        PlayDetails p = new PlayDetails();
        p.playId = ((Number) r.get("IDplays")).intValue();
        p.hallId = ((Number) r.get("IDhall")).intValue();
        p.title = String.valueOf(r.get("title"));
        p.start = String.valueOf(r.get("start"));
        p.durationMin = ((Number) r.get("durationMin")).intValue();
        p.status = String.valueOf(r.get("status"));
        return p;
    }

    private static class PlayDetails {
        int playId;
        int hallId;
        String title;
        String start;
        int durationMin;
        String status;
    }

    private static class HallGrid {
        int rows;
        int cols;
        int capacity;
    }

    // hall size for the grid
    private HallGrid findHallGrid(int hallId) {
        return jdbc.queryForObject("""
            SELECT rows, columns, capacity
            FROM Halls
            WHERE IDhall = ?
        """, (rs, rowNum) -> {
            HallGrid g = new HallGrid();
            g.rows = rs.getInt("rows");
            g.cols = rs.getInt("columns");
            g.capacity = rs.getInt("capacity");
            return g;
        }, hallId);
    }

    // free or taken seats list
    private List<SeatView> findSeatsForPlay(int playId) {
        final String sql = """
            SELECT s.IDseat AS seatId,
                   s.seatNumber AS seatNumber,
                   CASE WHEN EXISTS (
                        SELECT 1
                        FROM Tickets t
                        WHERE t.IDplay = p.IDplays
                          AND t.IDseat = s.IDseat
                          AND t.status NOT IN ('CANCELED','CANCELLED')
                   ) THEN 0 ELSE 1 END AS isFree
            FROM Plays p
            JOIN Seats s ON s.IDhall = p.IDhall
            WHERE p.IDplays = ?
            ORDER BY s.seatNumber
        """;

        return jdbc.query(sql, (rs, rowNum) -> {
            SeatView s = new SeatView();
            s.setSeatId(rs.getInt("seatId"));
            s.setSeatNumber(rs.getInt("seatNumber"));
            s.setFree(rs.getInt("isFree") == 1);
            return s;
        }, playId);
    }

    public static class SeatView {
        private int seatId;
        private int seatNumber;
        private boolean free;

        public int getSeatId() { return seatId; }
        public void setSeatId(int seatId) { this.seatId = seatId; }

        public int getSeatNumber() { return seatNumber; }
        public void setSeatNumber(int seatNumber) { this.seatNumber = seatNumber; }

        public boolean isFree() { return free; }
        public void setFree(boolean free) { this.free = free; }
    }

    private static class SeatRow {
        int seatId;
        int hallId;
        int seatNumber;

        SeatRow(int seatId, int hallId, int seatNumber) {
            this.seatId = seatId;
            this.hallId = hallId;
            this.seatNumber = seatNumber;
        }
    }

    // seat info for selected seat ids
    private List<SeatRow> fetchSeatsByIds(List<Integer> seatIds) {
        if (seatIds == null || seatIds.isEmpty()) return List.of();

        String placeholders = seatIds.stream().map(x -> "?").collect(Collectors.joining(","));
        String sql = "SELECT IDseat, IDhall, seatNumber FROM Seats WHERE IDseat IN (" + placeholders + ")";

        List<Map<String, Object>> rows = jdbc.queryForList(sql, seatIds.toArray());
        List<SeatRow> out = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            int id = ((Number) r.get("IDseat")).intValue();
            int hall = ((Number) r.get("IDhall")).intValue();
            int num = ((Number) r.get("seatNumber")).intValue();
            out.add(new SeatRow(id, hall, num));
        }
        return out;
    }

    // seats taken for this play
    private List<Integer> findTakenSeatNumbers(int playId, List<Integer> seatIds) {
        if (seatIds == null || seatIds.isEmpty()) return List.of();

        String placeholders = seatIds.stream().map(x -> "?").collect(Collectors.joining(","));

        String sql =
                "SELECT s.seatNumber " +
                        "FROM Tickets t " +
                        "JOIN Seats s ON s.IDseat = t.IDseat " +
                        "WHERE t.IDplay = ? " +
                        "  AND t.IDseat IN (" + placeholders + ") " +
                        "  AND t.status NOT IN ('CANCELED','CANCELLED')";

        Object[] args = new Object[1 + seatIds.size()];
        args[0] = playId;
        for (int i = 0; i < seatIds.size(); i++) args[i + 1] = seatIds.get(i);

        List<Map<String, Object>> rows = jdbc.queryForList(sql, args);

        List<Integer> out = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            out.add(((Number) r.get("seatNumber")).intValue());
        }
        return out;
    }

    // tickets in my tickets page
    private List<TicketView> findTicketsForCustomer(int customerId) {
        final String sql = """
            SELECT
              t.IDticket,
              t.status,
              t.discount,
              p.title AS playTitle,
              p.start AS playStart,
              s.seatNumber AS seatNumber
            FROM Tickets t
            JOIN Plays p ON p.IDplays = t.IDplay
            JOIN Seats s ON s.IDseat = t.IDseat
            WHERE t.IDCustomer = ?
            ORDER BY p.start DESC, t.IDticket DESC
        """;

        return jdbc.query(sql, (rs, rowNum) -> {
            TicketView tv = new TicketView();
            tv.setIDticket(rs.getInt("IDticket"));
            tv.setStatus(rs.getString("status"));
            tv.setDiscount(rs.getDouble("discount"));
            tv.setPlayTitle(rs.getString("playTitle"));
            tv.setPlayStart(rs.getString("playStart"));
            tv.setSeatNumber(rs.getInt("seatNumber"));
            return tv;
        }, customerId);
    }

    public static class TicketView {
        private int IDticket;
        private String status;
        private double discount;
        private String playTitle;
        private String playStart;
        private int seatNumber;

        public int getIDticket() { return IDticket; }
        public void setIDticket(int IDticket) { this.IDticket = IDticket; }

        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }

        public double getDiscount() { return discount; }
        public void setDiscount(double discount) { this.discount = discount; }

        public String getPlayTitle() { return playTitle; }
        public void setPlayTitle(String playTitle) { this.playTitle = playTitle; }

        public String getPlayStart() { return playStart; }
        public void setPlayStart(String playStart) { this.playStart = playStart; }

        public int getSeatNumber() { return seatNumber; }
        public void setSeatNumber(int seatNumber) { this.seatNumber = seatNumber; }
    }
}
