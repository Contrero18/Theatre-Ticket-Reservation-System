/**
 * Clasa pentru administrarea aplicatiei
 *
 * @author Buboaca Justin
 * @version Ianuarie 2026
 */


package Teatru.Teatru.controller;

import jakarta.servlet.http.HttpSession;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.regex.Pattern;

@Controller
public class AdminController {

    private final JdbcTemplate jdbc;

    private static final int PAGE_SIZE = 10;

    private static final String ACTOR_DOMAIN = "@theatre.com";
    private static final String ADMIN_DOMAIN = "@admin.theatre.com";

    private static final Pattern CUSTOMER_EMAIL = Pattern.compile("^.+@.+\\..+$");

    private static final Pattern NAME_PATTERN = Pattern.compile("^\\p{Lu}\\p{L}*$");
    private static final Pattern PHONE_PATTERN = Pattern.compile("^\\+40-\\d{3}-\\d{3}-\\d{3}$");
    private static final Pattern PASS_UPPER = Pattern.compile(".*[A-Z].*");
    private static final Pattern PASS_DIGIT = Pattern.compile(".*\\d.*");
    private static final Pattern PASS_SPECIAL = Pattern.compile(".*[^A-Za-z0-9].*");
    private static final DateTimeFormatter PLAY_START_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final Pattern AGE_RATING_PATTERN = Pattern.compile("^\\d{1,2}\\+$");

    public AdminController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // admin page and pagination data
    @GetMapping("/admin")
    public String adminPage(HttpSession session, Model model,
                            @RequestParam(defaultValue = "0") int ticketPage,
                            @RequestParam(defaultValue = "0") int hallPage,
                            @RequestParam(defaultValue = "0") int playPage,
                            @RequestParam(defaultValue = "0") int customerPage,
                            @RequestParam(defaultValue = "0") int actorPage,
                            @RequestParam(defaultValue = "0") int adminPage,
                            @RequestParam(required = false) String error,
                            @RequestParam(required = false) String info) {

        if (!isLoggedIn(session)) return "redirect:/login?error=Please+login+first.";
        if (!hasRole(session, "ADMIN")) return "redirect:/login?error=Admin+access+required.";

        addCommon(model, session);

        if (error != null) model.addAttribute("error", decodePlus(error));
        if (info != null) model.addAttribute("info", decodePlus(info));

        ticketPage = Math.max(0, ticketPage);
        hallPage = Math.max(0, hallPage);
        playPage = Math.max(0, playPage);
        customerPage = Math.max(0, customerPage);
        actorPage = Math.max(0, actorPage);
        adminPage = Math.max(0, adminPage);

        int ticketTotal = safeInt(jdbc.queryForObject("""
            SELECT COUNT(*)
            FROM Tickets t
            LEFT JOIN Persons pe ON pe.IDperson = t.IDCustomer
            WHERE NOT (pe.IDperson IS NULL AND t.status IN ('CANCELED','CANCELLED'))
        """, Integer.class));
        int ticketTotalPages = Math.max(1, (int) Math.ceil(ticketTotal / (double) PAGE_SIZE));
        ticketPage = Math.min(ticketPage, ticketTotalPages - 1);

        int hallTotal = safeInt(jdbc.queryForObject("SELECT COUNT(*) FROM Halls", Integer.class));
        int hallTotalPages = Math.max(1, (int) Math.ceil(hallTotal / (double) PAGE_SIZE));
        hallPage = Math.min(hallPage, hallTotalPages - 1);

        int playTotal = safeInt(jdbc.queryForObject("SELECT COUNT(*) FROM Plays", Integer.class));
        int playTotalPages = Math.max(1, (int) Math.ceil(playTotal / (double) PAGE_SIZE));
        playPage = Math.min(playPage, playTotalPages - 1);

        int customerTotal = safeInt(jdbc.queryForObject("""
            SELECT COUNT(*)
            FROM Persons
            WHERE accountType = 'CUSTOMER'
        """, Integer.class));
        int customerTotalPages = Math.max(1, (int) Math.ceil(customerTotal / (double) PAGE_SIZE));
        customerPage = Math.min(customerPage, customerTotalPages - 1);

        int actorTotal = safeInt(jdbc.queryForObject("""
            SELECT COUNT(*)
            FROM Persons
            WHERE accountType = 'ACTOR'
        """, Integer.class));
        int actorTotalPages = Math.max(1, (int) Math.ceil(actorTotal / (double) PAGE_SIZE));
        actorPage = Math.min(actorPage, actorTotalPages - 1);

        int adminTotal = safeInt(jdbc.queryForObject("""
            SELECT COUNT(*)
            FROM Persons
            WHERE accountType = 'ADMIN'
        """, Integer.class));
        int adminTotalPages = Math.max(1, (int) Math.ceil(adminTotal / (double) PAGE_SIZE));
        adminPage = Math.min(adminPage, adminTotalPages - 1);

        model.addAttribute("ticketPage", ticketPage);
        model.addAttribute("ticketTotalPages", ticketTotalPages);

        model.addAttribute("hallPage", hallPage);
        model.addAttribute("hallTotalPages", hallTotalPages);

        model.addAttribute("playPage", playPage);
        model.addAttribute("playTotalPages", playTotalPages);

        model.addAttribute("customerPage", customerPage);
        model.addAttribute("customerTotalPages", customerTotalPages);

        model.addAttribute("actorPage", actorPage);
        model.addAttribute("actorTotalPages", actorTotalPages);

        model.addAttribute("adminPage", adminPage);
        model.addAttribute("adminTotalPages", adminTotalPages);

        model.addAttribute("ticketsPage", findTicketsPage(ticketPage, PAGE_SIZE));
        model.addAttribute("hallsPage", findHallsPage(hallPage, PAGE_SIZE));
        model.addAttribute("playsPage", findPlaysPage(playPage, PAGE_SIZE));

        model.addAttribute("customersPage", findCustomersPage(customerPage, PAGE_SIZE));
        model.addAttribute("actorsPage", findActorsPage(actorPage, PAGE_SIZE));
        model.addAttribute("adminsPage", findAdminsPage(adminPage, PAGE_SIZE));

        model.addAttribute("allHalls", findAllHalls());
        model.addAttribute("allPlaysForAssign", findPlaysForAssign());
        model.addAttribute("allActors", findAllActors());

        List<StatGroup> stats = computeStatsGrouped();
        model.addAttribute("stats", stats);
        int max = stats.stream().mapToInt(s -> s.paidTickets).max().orElse(0);
        model.addAttribute("statsMaxTickets", Math.max(1, max));

        model.addAttribute("topCustomers", findTop5Customers());
        model.addAttribute("topActors", findTop5Actors());

        return "admin";
    }

    // ajax fragments for admin tabs
    @GetMapping("/admin/fragment/tickets")
    public String ticketsFragment(@RequestParam(defaultValue = "0") int page,
                                  HttpSession session, Model model) {
        if (!isLoggedIn(session) || !hasRole(session, "ADMIN")) return "redirect:/login";

        addCommon(model, session);

        page = Math.max(0, page);

        int ticketTotal = safeInt(jdbc.queryForObject("""
            SELECT COUNT(*)
            FROM Tickets t
            LEFT JOIN Persons pe ON pe.IDperson = t.IDCustomer
            WHERE NOT (pe.IDperson IS NULL AND t.status IN ('CANCELED','CANCELLED'))
        """, Integer.class));
        int ticketTotalPages = Math.max(1, (int) Math.ceil(ticketTotal / (double) PAGE_SIZE));
        page = Math.min(page, ticketTotalPages - 1);

        model.addAttribute("ticketsPage", findTicketsPage(page, PAGE_SIZE));
        model.addAttribute("ticketPage", page);
        model.addAttribute("ticketTotalPages", ticketTotalPages);

        return "admin :: ticketsContent";
    }

    @GetMapping("/admin/fragment/halls")
    public String hallsFragment(@RequestParam(defaultValue = "0") int page,
                                HttpSession session, Model model) {
        if (!isLoggedIn(session) || !hasRole(session, "ADMIN")) return "redirect:/login";

        addCommon(model, session);

        page = Math.max(0, page);

        int hallTotal = safeInt(jdbc.queryForObject("SELECT COUNT(*) FROM Halls", Integer.class));
        int hallTotalPages = Math.max(1, (int) Math.ceil(hallTotal / (double) PAGE_SIZE));
        page = Math.min(page, hallTotalPages - 1);

        model.addAttribute("hallsPage", findHallsPage(page, PAGE_SIZE));
        model.addAttribute("hallPage", page);
        model.addAttribute("hallTotalPages", hallTotalPages);

        return "admin :: hallsContent";
    }

    @GetMapping("/admin/fragment/plays")
    public String playsFragment(@RequestParam(defaultValue = "0") int page,
                                HttpSession session, Model model) {
        if (!isLoggedIn(session) || !hasRole(session, "ADMIN")) return "redirect:/login";

        addCommon(model, session);

        page = Math.max(0, page);

        int playTotal = safeInt(jdbc.queryForObject("SELECT COUNT(*) FROM Plays", Integer.class));
        int playTotalPages = Math.max(1, (int) Math.ceil(playTotal / (double) PAGE_SIZE));
        page = Math.min(page, playTotalPages - 1);

        model.addAttribute("playsPage", findPlaysPage(page, PAGE_SIZE));
        model.addAttribute("playPage", page);
        model.addAttribute("playTotalPages", playTotalPages);

        return "admin :: playsContent";
    }

    @GetMapping("/admin/fragment/customers")
    public String customersFragment(@RequestParam(defaultValue = "0") int page,
                                    HttpSession session, Model model) {
        if (!isLoggedIn(session) || !hasRole(session, "ADMIN")) return "redirect:/login";
        addCommon(model, session);

        page = Math.max(0, page);

        int total = safeInt(jdbc.queryForObject("""
            SELECT COUNT(*) FROM Persons WHERE accountType='CUSTOMER'
        """, Integer.class));
        int totalPages = Math.max(1, (int) Math.ceil(total / (double) PAGE_SIZE));
        page = Math.min(page, totalPages - 1);

        model.addAttribute("customersPage", findCustomersPage(page, PAGE_SIZE));
        model.addAttribute("customerPage", page);
        model.addAttribute("customerTotalPages", totalPages);

        return "admin :: customersContent";
    }

    @GetMapping("/admin/fragment/actors")
    public String actorsFragment(@RequestParam(defaultValue = "0") int page,
                                 HttpSession session, Model model) {
        if (!isLoggedIn(session) || !hasRole(session, "ADMIN")) return "redirect:/login";
        addCommon(model, session);

        page = Math.max(0, page);

        int total = safeInt(jdbc.queryForObject("""
            SELECT COUNT(*) FROM Persons WHERE accountType='ACTOR'
        """, Integer.class));
        int totalPages = Math.max(1, (int) Math.ceil(total / (double) PAGE_SIZE));
        page = Math.min(page, totalPages - 1);

        model.addAttribute("actorsPage", findActorsPage(page, PAGE_SIZE));
        model.addAttribute("actorPage", page);
        model.addAttribute("actorTotalPages", totalPages);

        return "admin :: actorsContent";
    }

    @GetMapping("/admin/fragment/admins")
    public String adminsFragment(@RequestParam(defaultValue = "0") int page,
                                 HttpSession session, Model model) {
        if (!isLoggedIn(session) || !hasRole(session, "ADMIN")) return "redirect:/login";
        addCommon(model, session);

        page = Math.max(0, page);

        int total = safeInt(jdbc.queryForObject("""
            SELECT COUNT(*) FROM Persons WHERE accountType='ADMIN'
        """, Integer.class));
        int totalPages = Math.max(1, (int) Math.ceil(total / (double) PAGE_SIZE));
        page = Math.min(page, totalPages - 1);

        model.addAttribute("adminsPage", findAdminsPage(page, PAGE_SIZE));
        model.addAttribute("adminPage", page);
        model.addAttribute("adminTotalPages", totalPages);

        return "admin :: adminsContent";
    }

    // seats
    @GetMapping("/admin/seats")
    public String adminSeats(@RequestParam int playId, HttpSession session, Model model) {
        if (!isLoggedIn(session) || !hasRole(session, "ADMIN")) {
            model.addAttribute("hallCols", 1);
            model.addAttribute("seats", List.of());
            model.addAttribute("seatsError", "Unauthorized (please login as admin).");
            return "fragments/admin-seats :: adminSeatsGrid";
        }

        if (playId <= 0) {
            model.addAttribute("hallCols", 1);
            model.addAttribute("seats", List.of());
            model.addAttribute("seatsError", "Invalid playId (0). Select a play first.");
            return "fragments/admin-seats :: adminSeatsGrid";
        }

        List<Map<String, Object>> playRows = jdbc.queryForList("""
        SELECT
          p.IDhall AS hallId,
          (SELECT h.columns FROM Halls h WHERE h.IDhall = p.IDhall) AS hallCols
        FROM Plays p
        WHERE p.IDplays = ?
    """, playId);

        if (playRows.isEmpty() || playRows.get(0).get("hallId") == null) {
            model.addAttribute("hallCols", 1);
            model.addAttribute("seats", List.of());
            model.addAttribute("seatsError", "Play not found or has no hall.");
            return "fragments/admin-seats :: adminSeatsGrid";
        }

        Map<String, Object> pr = playRows.get(0);
        int hallId = ((Number) pr.get("hallId")).intValue();
        int hallCols = (pr.get("hallCols") == null) ? 1 : ((Number) pr.get("hallCols")).intValue();

        List<Map<String, Object>> seats = jdbc.queryForList("""
        SELECT
          s.IDseat AS seatId,
          s.seatNumber AS seatNumber,
          CASE
            WHEN EXISTS (
              SELECT 1
              FROM Tickets t
              WHERE t.IDplay = ?
                AND t.IDseat = s.IDseat
                AND t.status NOT IN ('CANCELED','CANCELLED')
            ) THEN 0
            ELSE 1
          END AS free
        FROM Seats s
        WHERE s.IDhall = ?
        ORDER BY s.seatNumber ASC
    """, playId, hallId);

        model.addAttribute("hallCols", Math.max(1, hallCols));
        model.addAttribute("seats", seats);
        model.addAttribute("seatsError", null);

        return "fragments/admin-seats :: adminSeatsGrid";
    }

    // selected play
    @GetMapping("/admin/play-info")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> adminPlayInfo(@RequestParam int playId,
                                                             HttpSession session) {
        if (!isLoggedIn(session) || !hasRole(session, "ADMIN")) {
            return ResponseEntity.status(401).body(Map.of("ok", false, "error", "Unauthorized"));
        }

        List<Map<String, Object>> rows = jdbc.queryForList("""
            SELECT
              p.IDplays AS playId,
              p.IDhall  AS hallId,
              (SELECT h.capacity FROM Halls h WHERE h.IDhall = p.IDhall) AS capacity
            FROM Plays p
            WHERE p.IDplays = ?
        """, playId);

        if (rows.isEmpty() || rows.get(0).get("capacity") == null) {
            return ResponseEntity.ok(Map.of("ok", false, "error", "Play not found"));
        }

        Map<String, Object> r = rows.get(0);
        int hallId = ((Number) r.get("hallId")).intValue();
        int capacity = ((Number) r.get("capacity")).intValue();

        Map<String, Object> out = new HashMap<>();
        out.put("ok", true);
        out.put("playId", playId);
        out.put("hallId", hallId);
        out.put("capacity", capacity);

        return ResponseEntity.ok(out);
    }

    // halls and plays, delete and create
    @PostMapping("/admin/halls/create")
    @Transactional
    public String createHall(@RequestParam int rows,
                             @RequestParam int cols,
                             @RequestParam int capacity,
                             HttpSession session) {

        if (!isLoggedIn(session) || !hasRole(session, "ADMIN"))
            return "redirect:/login?error=Admin+access+required.";

        if (rows <= 0 || cols <= 0)
            return "redirect:/admin?error=Rows+and+columns+must+be+positive.";

        long expectedCapLong = (long) rows * (long) cols;
        if (expectedCapLong > Integer.MAX_VALUE) {
            return "redirect:/admin?error=" + enc("Rows × Columns is too large.");
        }
        int expectedCapacity = (int) expectedCapLong;

        if (capacity <= 0)
            return "redirect:/admin?error=Capacity+must+be+positive.";

        if (capacity != expectedCapacity) {
            String msg = "Capacity must equal Rows × Columns (" + expectedCapacity + ").";
            return "redirect:/admin?error=" + enc(msg);
        }

        jdbc.update("INSERT INTO Halls(capacity, rows, columns) VALUES (?,?,?)",
                expectedCapacity, rows, cols);

        Integer hallId = jdbc.queryForObject("SELECT last_insert_rowid()", Integer.class);
        if (hallId == null) return "redirect:/admin?error=Hall+creation+failed.";

        for (int n = 1; n <= expectedCapacity; n++) {
            jdbc.update("INSERT INTO Seats(IDhall, seatNumber) VALUES (?,?)", hallId, n);
        }

        return "redirect:/admin?info=Hall+created.";
    }

    @PostMapping("/admin/halls/delete")
    @Transactional
    public String deleteHall(@RequestParam int hallId, HttpSession session) {

        if (!isLoggedIn(session) || !hasRole(session, "ADMIN"))
            return "redirect:/login?error=Admin+access+required.";

        List<Integer> playIds = jdbc.query("""
            SELECT IDplays FROM Plays WHERE IDhall = ?
        """, (rs, rn) -> rs.getInt("IDplays"), hallId);

        for (Integer pid : playIds) {
            jdbc.update("DELETE FROM ActorsPerformances WHERE IDperformance = ?", pid);
            jdbc.update("DELETE FROM Tickets WHERE IDplay = ?", pid);
        }

        jdbc.update("DELETE FROM Plays WHERE IDhall = ?", hallId);
        jdbc.update("DELETE FROM Seats WHERE IDhall = ?", hallId);
        jdbc.update("DELETE FROM Halls WHERE IDhall = ?", hallId);

        return "redirect:/admin?info=Hall+deleted.";
    }

    @PostMapping("/admin/plays/create")
    @Transactional
    public String createPlay(@RequestParam String title,
                             @RequestParam String start,
                             @RequestParam int durationMin,
                             @RequestParam String ageRating,
                             @RequestParam int hallId,
                             HttpSession session) {

        if (!isLoggedIn(session) || !hasRole(session, "ADMIN"))
            return "redirect:/login?error=Admin+access+required.";

        if (title == null || title.isBlank()) return "redirect:/admin?error=Title+is+required.";
        if (start == null || start.isBlank()) return "redirect:/admin?error=Start+is+required.";
        if (durationMin <= 0) return "redirect:/admin?error=Duration+must+be+positive.";
        if (ageRating == null || ageRating.isBlank()) return "redirect:/admin?error=Age+rating+is+required.";

        String cleanTitle = title.trim();
        if (cleanTitle.length() < 2 || cleanTitle.length() > 80) {
            return "redirect:/admin?error=" + enc("Title must be between 2 and 80 characters.");
        }

        LocalDateTime startDt;
        try {
            startDt = LocalDateTime.parse(start.trim(), PLAY_START_FMT);
        } catch (DateTimeParseException ex) {
            return "redirect:/admin?error=" + enc("Start must be YYYY-MM-DD HH:MM:SS (e.g., 2026-02-05 19:00:00).");
        }

        String cleanAge = ageRating.trim();
        if (!AGE_RATING_PATTERN.matcher(cleanAge).matches()) {
            return "redirect:/admin?error=" + enc("Age rating must look like 0+ , 6+ , 12+ , 16+ , 18+ .");
        }

        Integer existsHall = jdbc.queryForObject("SELECT COUNT(*) FROM Halls WHERE IDhall = ?", Integer.class, hallId);
        if (existsHall == null || existsHall == 0) return "redirect:/admin?error=Hall+not+found.";

        jdbc.update("""
            INSERT INTO Plays(IDhall, title, start, durationMin, status, ageRating)
            VALUES (?, ?, ?, ?, 'SCHEDULED', ?)
        """, hallId, cleanTitle, startDt.format(PLAY_START_FMT), durationMin, cleanAge);

        return "redirect:/admin?info=Play+created+(SCHEDULED).";
    }

    @PostMapping("/admin/plays/cancel")
    @Transactional
    public String cancelPlay(@RequestParam int playId, HttpSession session) {
        if (!isLoggedIn(session) || !hasRole(session, "ADMIN"))
            return "redirect:/login?error=Admin+access+required.";

        Integer ok = jdbc.queryForObject("SELECT COUNT(*) FROM Plays WHERE IDplays = ?", Integer.class, playId);
        if (ok == null || ok == 0) return "redirect:/admin?error=Play+not+found.";

        jdbc.update("UPDATE Plays SET status='CANCELED' WHERE IDplays = ?", playId);
        jdbc.update("UPDATE Tickets SET status='CANCELED' WHERE IDplay = ?", playId);

        return "redirect:/admin?info=Play+canceled.";
    }

    @PostMapping("/admin/plays/finish")
    @Transactional
    public String finishPlay(@RequestParam int playId, HttpSession session) {

        if (!isLoggedIn(session) || !hasRole(session, "ADMIN"))
            return "redirect:/login?error=Admin+access+required.";

        Integer ok = jdbc.queryForObject("""
            SELECT COUNT(*)
            FROM Plays
            WHERE IDplays = ? AND status = 'SCHEDULED'
        """, Integer.class, playId);

        if (ok == null || ok == 0)
            return "redirect:/admin?error=Only+SCHEDULED+plays+can+be+finished.";

        jdbc.update("""
            UPDATE Plays
            SET status = 'FINISHED'
            WHERE IDplays = ?
        """, playId);

        return "redirect:/admin?info=Play+marked+as+FINISHED.";
    }

    @PostMapping("/admin/plays/delete")
    @Transactional
    public String deletePlay(@RequestParam int playId, HttpSession session) {
        if (!isLoggedIn(session) || !hasRole(session, "ADMIN"))
            return "redirect:/login?error=Admin+access+required.";

        jdbc.update("DELETE FROM ActorsPerformances WHERE IDperformance = ?", playId);
        jdbc.update("DELETE FROM Tickets WHERE IDplay = ?", playId);
        jdbc.update("DELETE FROM Plays WHERE IDplays = ?", playId);

        return "redirect:/admin?info=Play+deleted.";
    }

    // assign actors to a play
    @PostMapping("/admin/assign-actors")
    @Transactional
    public String assignActors(@RequestParam int playId,
                               @RequestParam(name = "actorIds") List<Integer> actorIds,
                               HttpSession session) {

        if (!isLoggedIn(session) || !hasRole(session, "ADMIN"))
            return "redirect:/login?error=Admin+access+required.";

        if (actorIds == null || actorIds.isEmpty())
            return "redirect:/admin?error=Please+select+at+least+one+actor.";

        Integer p = jdbc.queryForObject("SELECT COUNT(*) FROM Plays WHERE IDplays = ?", Integer.class, playId);
        if (p == null || p == 0) return "redirect:/admin?error=Play+not+found.";

        for (Integer actorId : actorIds) {
            Integer a = jdbc.queryForObject("SELECT COUNT(*) FROM Actors WHERE IDperson = ?", Integer.class, actorId);
            if (a == null || a == 0) continue;

            Integer already = jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM ActorsPerformances
                WHERE IDperformance = ? AND IDactor = ?
            """, Integer.class, playId, actorId);

            if (already != null && already > 0) continue;

            jdbc.update("INSERT INTO ActorsPerformances(IDperformance, IDactor) VALUES (?,?)", playId, actorId);
        }

        return "redirect:/admin?info=Actors+assigned.";
    }

    // create accounts (admin/actor/customer)
    @PostMapping("/admin/accounts/create")
    @Transactional
    public String createAccount(@RequestParam String firstName,
                                @RequestParam String lastName,
                                @RequestParam(required = false) String email,
                                @RequestParam String password,
                                @RequestParam(required = false) String phone,
                                @RequestParam String accountType,
                                @RequestParam(required = false) String hireDate,
                                @RequestParam(required = false) Double feePerPerformance,
                                HttpSession session) {

        if (!isLoggedIn(session) || !hasRole(session, "ADMIN"))
            return "redirect:/login?error=Admin+access+required.";

        String fn = firstName == null ? "" : firstName.trim();
        String ln = lastName == null ? "" : lastName.trim();
        String pw = password == null ? "" : password;
        String ph = phone == null ? "" : phone.trim();

        if (fn.isBlank()) return "redirect:/admin?error=First+name+required.";
        if (ln.isBlank()) return "redirect:/admin?error=Last+name+required.";
        if (pw.isBlank()) return "redirect:/admin?error=Password+required.";

        if (!NAME_PATTERN.matcher(fn).matches()) {
            return "redirect:/admin?error=" + enc("First name must contain only letters and start with a capital letter.");
        }
        if (!NAME_PATTERN.matcher(ln).matches()) {
            return "redirect:/admin?error=" + enc("Last name must contain only letters and start with a capital letter.");
        }

        if (pw.length() < 8
                || !PASS_UPPER.matcher(pw).matches()
                || !PASS_DIGIT.matcher(pw).matches()
                || !PASS_SPECIAL.matcher(pw).matches()) {
            return "redirect:/admin?error=" + enc("Password must be 8+ chars and include: 1 uppercase, 1 number, 1 special character.");
        }

        if (ph.isBlank()) {
            return "redirect:/admin?error=" + enc("Phone is required.");
        }
        if (!PHONE_PATTERN.matcher(ph).matches()) {
            return "redirect:/admin?error=" + enc("Phone must match +40-700-999-999.");
        }

        if (!List.of("ADMIN", "ACTOR", "CUSTOMER").contains(accountType))
            return "redirect:/admin?error=You+can+create+only+ADMIN,+ACTOR,+CUSTOMER.";

        String finalEmail;

        if ("CUSTOMER".equals(accountType)) {
            if (email == null || email.isBlank()) return "redirect:/admin?error=Email+required+for+customer.";
            String cleanEmail = email.trim().toLowerCase();
            if (!CUSTOMER_EMAIL.matcher(cleanEmail).matches()) return "redirect:/admin?error=Invalid+email.";
            finalEmail = cleanEmail;
        } else if ("ACTOR".equals(accountType)) {
            finalEmail = generateUniqueEmail(fn, ln, ACTOR_DOMAIN);
        } else {
            finalEmail = generateUniqueEmail(fn, ln, ADMIN_DOMAIN);
        }

        Integer exists = jdbc.queryForObject("SELECT COUNT(*) FROM Persons WHERE email = ?", Integer.class, finalEmail);
        if (exists != null && exists > 0) return "redirect:/admin?error=Email+already+exists.";

        if ("ACTOR".equals(accountType)) {
            if (hireDate == null || hireDate.isBlank()) return "redirect:/admin?error=Hire+date+required+for+actor.";
            try {
                LocalDate.parse(hireDate.trim());
            } catch (DateTimeParseException ex) {
                return "redirect:/admin?error=" + enc("Hire date must be a valid date (YYYY-MM-DD).");
            }

            if (feePerPerformance == null) return "redirect:/admin?error=Fee+required+for+actor.";
            if (feePerPerformance < 0) return "redirect:/admin?error=" + enc("Fee per performance must be >= 0.");
        }

        jdbc.update("""
            INSERT INTO Persons(firstName, lastName, email, phone, accountType, password)
            VALUES (?, ?, ?, ?, ?, ?)
        """, fn, ln, finalEmail, ph, accountType, pw);

        Integer newId = jdbc.queryForObject("SELECT last_insert_rowid()", Integer.class);
        if (newId == null) return "redirect:/admin?error=Account+creation+failed.";

        if ("CUSTOMER".equals(accountType)) {
            jdbc.update("""
                INSERT INTO Customers(IDperson, createdAt, loyaltyPoints, totalTicketsBought)
                VALUES (?, datetime('now'), 0, 0)
            """, newId);
        } else if ("ACTOR".equals(accountType)) {
            jdbc.update("""
                INSERT INTO Actors(IDperson, hireDate, feePerPerformance)
                VALUES (?, ?, ?)
            """, newId, hireDate.trim(), feePerPerformance);
        }

        return "redirect:/admin?info=" + enc("Account created: " + finalEmail);
    }

    // create tickets for multiple seats
    @PostMapping("/admin/tickets/create")
    @Transactional
    public String createTicketsMulti(@RequestParam String customerEmail,
                                     @RequestParam int playId,
                                     @RequestParam String seatIds,
                                     @RequestParam double discount,
                                     HttpSession session) {

        if (!isLoggedIn(session) || !hasRole(session, "ADMIN"))
            return "redirect:/login?error=Admin+access+required.";

        String emailClean = (customerEmail == null) ? "" : customerEmail.trim().toLowerCase();
        if (emailClean.isBlank())
            return "redirect:/admin?error=" + enc("Customer email required.");
        if (!CUSTOMER_EMAIL.matcher(emailClean).matches())
            return "redirect:/admin?error=" + enc("Invalid email format.");

        if (playId <= 0)
            return "redirect:/admin?error=" + enc("Select a play.");
        if (seatIds == null || seatIds.trim().isBlank())
            return "redirect:/admin?error=" + enc("Select at least one seat.");

        double disc = Math.max(0.0, Math.min(100.0, discount));

        Integer customerId;
        try {
            customerId = jdbc.queryForObject("""
                SELECT IDperson
                FROM Persons
                WHERE email = ? AND accountType = 'CUSTOMER'
            """, Integer.class, emailClean);
        } catch (EmptyResultDataAccessException ex) {
            customerId = null;
        }

        if (customerId == null)
            return "redirect:/admin?error=" + enc("Customer not found.");

        List<Map<String, Object>> playRows = jdbc.queryForList("""
            SELECT p.IDhall AS hallId, p.status AS status
            FROM Plays p
            WHERE p.IDplays = ?
        """, playId);

        if (playRows.isEmpty())
            return "redirect:/admin?error=" + enc("Play not found.");

        Map<String, Object> pr = playRows.get(0);
        String playStatus = String.valueOf(pr.get("status"));
        if (!"SCHEDULED".equals(playStatus)) {
            return "redirect:/admin?error=" + enc("Tickets can be created only for SCHEDULED plays.");
        }

        int hallId = ((Number) pr.get("hallId")).intValue();

        LinkedHashSet<Integer> set = new LinkedHashSet<>();
        for (String part : seatIds.split(",")) {
            part = part.trim();
            if (part.isEmpty()) continue;
            try {
                int v = Integer.parseInt(part);
                if (v > 0) set.add(v);
            } catch (NumberFormatException ignored) {}
        }

        if (set.isEmpty())
            return "redirect:/admin?error=" + enc("Select at least one valid seat.");

        List<Integer> ids = new ArrayList<>(set);
        Collections.sort(ids);

        String sqlOk =
                "SELECT COUNT(*) " +
                        "FROM Seats " +
                        "WHERE IDhall = ? AND IDseat IN (" + placeholders(ids.size()) + ")";

        Integer okCount = jdbc.queryForObject(sqlOk, concatArgs(hallId, ids), Integer.class);

        if (okCount == null || okCount != ids.size()) {
            return "redirect:/admin?error=" + enc("Some selected seats do not belong to this hall.");
        }

        String sqlTaken =
                "SELECT COUNT(*) " +
                        "FROM Tickets " +
                        "WHERE IDplay = ? " +
                        "AND IDseat IN (" + placeholders(ids.size()) + ") " +
                        "AND status NOT IN ('CANCELED','CANCELLED')";

        Integer taken = jdbc.queryForObject(sqlTaken, concatArgs(playId, ids), Integer.class);

        if (taken != null && taken > 0) {
            return "redirect:/admin?error=" + enc("One or more selected seats are already taken.");
        }

        for (Integer seatId : ids) {
            jdbc.update("""
                INSERT INTO Tickets(IDplay, IDseat, IDCustomer, status, discount)
                VALUES (?, ?, ?, 'PAID', ?)
            """, playId, seatId, customerId, disc);
        }

        jdbc.update("""
            UPDATE Customers
            SET totalTicketsBought = COALESCE(totalTicketsBought,0) + ?,
                loyaltyPoints      = COALESCE(loyaltyPoints,0) + (10 * ?)
            WHERE IDperson = ?
        """, ids.size(), ids.size(), customerId);

        return "redirect:/admin?info=" + enc("Created " + ids.size() + " ticket(s).");
    }

    @PostMapping("/admin/tickets/cancel")
    @Transactional
    public String cancelTicket(@RequestParam int ticketId, HttpSession session) {
        if (!isLoggedIn(session) || !hasRole(session, "ADMIN"))
            return "redirect:/login?error=Admin+access+required.";

        Integer ok = jdbc.queryForObject("SELECT COUNT(*) FROM Tickets WHERE IDticket = ?", Integer.class, ticketId);
        if (ok == null || ok == 0) return "redirect:/admin?error=Ticket+not+found.";

        jdbc.update("UPDATE Tickets SET status='CANCELED' WHERE IDticket = ?", ticketId);
        return "redirect:/admin?info=Ticket+canceled.";
    }

    @PostMapping("/admin/customers/delete")
    @Transactional
    public String deleteCustomer(@RequestParam int personId, HttpSession session) {
        if (!isLoggedIn(session) || !hasRole(session, "ADMIN"))
            return "redirect:/login?error=Admin+access+required.";

        Integer ok = jdbc.queryForObject("""
            SELECT COUNT(*) FROM Persons
            WHERE IDperson = ? AND accountType = 'CUSTOMER'
        """, Integer.class, personId);

        if (ok == null || ok == 0) return "redirect:/admin?error=Customer+not+found.";

        jdbc.update("DELETE FROM Tickets WHERE IDCustomer = ?", personId);
        jdbc.update("DELETE FROM Customers WHERE IDperson = ?", personId);
        jdbc.update("DELETE FROM Persons WHERE IDperson = ?", personId);

        return "redirect:/admin?info=Customer+deleted.";
    }

    @PostMapping("/admin/actors/delete")
    @Transactional
    public String deleteActor(@RequestParam int personId, HttpSession session) {
        if (!isLoggedIn(session) || !hasRole(session, "ADMIN"))
            return "redirect:/login?error=Admin+access+required.";

        Integer ok = jdbc.queryForObject("""
            SELECT COUNT(*) FROM Persons
            WHERE IDperson = ? AND accountType = 'ACTOR'
        """, Integer.class, personId);

        if (ok == null || ok == 0) return "redirect:/admin?error=Actor+not+found.";

        jdbc.update("DELETE FROM ActorsPerformances WHERE IDactor = ?", personId);
        jdbc.update("DELETE FROM Actors WHERE IDperson = ?", personId);
        jdbc.update("DELETE FROM Persons WHERE IDperson = ?", personId);

        return "redirect:/admin?info=Actor+deleted.";
    }

    private List<TicketAdminView> findTicketsPage(int page, int size) {
        int offset = page * size;
        return jdbc.query("""
            SELECT
              t.IDticket,
              t.status,
              t.discount,
              p.title AS playTitle,
              p.start AS playStart,
              s.seatNumber AS seatNumber,
              pe.email AS customerEmail
            FROM Tickets t
            JOIN Plays p ON p.IDplays = t.IDplay
            JOIN Seats s ON s.IDseat = t.IDseat
            LEFT JOIN Persons pe ON pe.IDperson = t.IDCustomer
            WHERE NOT (pe.IDperson IS NULL AND t.status IN ('CANCELED','CANCELLED'))
            ORDER BY t.IDticket DESC
            LIMIT ? OFFSET ?
        """, (rs, rn) -> {
            TicketAdminView v = new TicketAdminView();
            v.IDticket = rs.getInt("IDticket");
            v.status = rs.getString("status");
            v.discount = rs.getDouble("discount");
            v.playTitle = rs.getString("playTitle");
            v.playStart = rs.getString("playStart");
            v.seatNumber = rs.getInt("seatNumber");
            v.customerEmail = rs.getString("customerEmail");
            return v;
        }, size, offset);
    }

    private List<HallView> findHallsPage(int page, int size) {
        int offset = page * size;
        return jdbc.query("""
            SELECT IDhall, capacity, rows, columns
            FROM Halls
            ORDER BY IDhall ASC
            LIMIT ? OFFSET ?
        """, (rs, rn) -> {
            HallView h = new HallView();
            h.IDhall = rs.getInt("IDhall");
            h.capacity = rs.getInt("capacity");
            h.rows = rs.getInt("rows");
            h.cols = rs.getInt("columns");
            return h;
        }, size, offset);
    }

    private List<PlayView> findPlaysPage(int page, int size) {
        int offset = page * size;
        return jdbc.query("""
            SELECT IDplays, IDhall, title, start, durationMin, status, ageRating
            FROM Plays
            ORDER BY start ASC
            LIMIT ? OFFSET ?
        """, (rs, rn) -> {
            PlayView p = new PlayView();
            p.IDplays = rs.getInt("IDplays");
            p.IDhall = rs.getInt("IDhall");
            p.title = rs.getString("title");
            p.start = rs.getString("start");
            p.durationMin = rs.getInt("durationMin");
            p.status = rs.getString("status");
            p.ageRating = rs.getString("ageRating");
            return p;
        }, size, offset);
    }

    private List<CustomerRow> findCustomersPage(int page, int size) {
        int offset = page * size;
        return jdbc.query("""
            SELECT
              p.IDperson,
              p.firstName,
              p.lastName,
              p.email,
              p.phone,
              c.createdAt,
              COALESCE(c.loyaltyPoints,0) AS loyaltyPoints,
              COALESCE(c.totalTicketsBought,0) AS totalTicketsBought
            FROM Persons p
            LEFT JOIN Customers c ON c.IDperson = p.IDperson
            WHERE p.accountType = 'CUSTOMER'
            ORDER BY p.lastName, p.firstName
            LIMIT ? OFFSET ?
        """, (rs, rn) -> {
            CustomerRow r = new CustomerRow();
            r.IDperson = rs.getInt("IDperson");
            r.fullName = rs.getString("firstName") + " " + rs.getString("lastName");
            r.email = rs.getString("email");
            r.phone = rs.getString("phone");
            r.createdAt = rs.getString("createdAt");
            r.loyaltyPoints = rs.getInt("loyaltyPoints");
            r.totalTicketsBought = rs.getInt("totalTicketsBought");
            return r;
        }, size, offset);
    }

    private List<ActorRow> findActorsPage(int page, int size) {
        int offset = page * size;
        return jdbc.query("""
            SELECT
              p.IDperson,
              p.firstName,
              p.lastName,
              p.email,
              p.phone,
              a.hireDate,
              a.feePerPerformance
            FROM Persons p
            LEFT JOIN Actors a ON a.IDperson = p.IDperson
            WHERE p.accountType = 'ACTOR'
            ORDER BY p.lastName, p.firstName
            LIMIT ? OFFSET ?
        """, (rs, rn) -> {
            ActorRow r = new ActorRow();
            r.IDperson = rs.getInt("IDperson");
            r.fullName = rs.getString("firstName") + " " + rs.getString("lastName");
            r.email = rs.getString("email");
            r.phone = rs.getString("phone");
            r.hireDate = rs.getString("hireDate");
            r.feePerPerformance = rs.getObject("feePerPerformance") == null ? null : rs.getDouble("feePerPerformance");
            return r;
        }, size, offset);
    }

    private List<AdminRow> findAdminsPage(int page, int size) {
        int offset = page * size;
        return jdbc.query("""
            SELECT
              IDperson,
              firstName,
              lastName,
              email,
              phone
            FROM Persons
            WHERE accountType = 'ADMIN'
            ORDER BY lastName, firstName
            LIMIT ? OFFSET ?
        """, (rs, rn) -> {
            AdminRow r = new AdminRow();
            r.IDperson = rs.getInt("IDperson");
            r.fullName = rs.getString("firstName") + " " + rs.getString("lastName");
            r.email = rs.getString("email");
            r.phone = rs.getString("phone");
            return r;
        }, size, offset);
    }

    private List<HallView> findAllHalls() {
        return jdbc.query("""
            SELECT IDhall, capacity, rows, columns
            FROM Halls
            ORDER BY IDhall ASC
        """, (rs, rn) -> {
            HallView h = new HallView();
            h.IDhall = rs.getInt("IDhall");
            h.capacity = rs.getInt("capacity");
            h.rows = rs.getInt("rows");
            h.cols = rs.getInt("columns");
            return h;
        });
    }

    private List<PlayPick> findPlaysForAssign() {
        return jdbc.query("""
            SELECT IDplays, title, start, status
            FROM Plays
            WHERE status <> 'CANCELED'
            ORDER BY start ASC
        """, (rs, rn) -> {
            PlayPick p = new PlayPick();
            p.IDplays = rs.getInt("IDplays");
            p.title = rs.getString("title");
            p.start = rs.getString("start");
            p.status = rs.getString("status");
            return p;
        });
    }

    private List<ActorView> findAllActors() {
        return jdbc.query("""
            SELECT a.IDperson, p.firstName, p.lastName, p.email
            FROM Actors a
            JOIN Persons p ON p.IDperson = a.IDperson
            ORDER BY p.lastName, p.firstName
        """, (rs, rn) -> {
            ActorView a = new ActorView();
            a.IDperson = rs.getInt("IDperson");
            a.fullName = rs.getString("firstName") + " " + rs.getString("lastName");
            a.email = rs.getString("email");
            return a;
        });
    }

    private List<StatGroup> computeStatsGrouped() {
        return jdbc.query("""
            SELECT
              p.title,
              p.durationMin,
              COUNT(*) AS playsCount,
              (SELECT COUNT(*)
               FROM Tickets t
               JOIN Plays p2 ON p2.IDplays = t.IDplay
               WHERE t.status = 'PAID'
                 AND p2.title = p.title
                 AND p2.durationMin = p.durationMin
              ) AS paidTickets
            FROM Plays p
            GROUP BY p.title, p.durationMin
            ORDER BY paidTickets DESC, playsCount DESC, p.title ASC;
        """, (rs, rn) -> {
            StatGroup g = new StatGroup();
            g.title = rs.getString("title");
            g.durationMin = rs.getInt("durationMin");
            g.playsCount = rs.getInt("playsCount");
            g.paidTickets = rs.getInt("paidTickets");
            return g;
        });
    }

    private List<TopCustomer> findTop5Customers() {
        return jdbc.query("""
            SELECT
              p.IDperson,
              p.firstName,
              p.lastName,
              p.email,
              (SELECT COUNT(*)
               FROM Tickets t
               WHERE t.IDCustomer = p.IDperson
                 AND t.status = 'PAID'
              ) AS paidTickets
            FROM Persons p
            WHERE p.accountType = 'CUSTOMER'
            ORDER BY paidTickets DESC, p.lastName ASC, p.firstName ASC
            LIMIT 5
        """, (rs, rn) -> {
            TopCustomer c = new TopCustomer();
            c.IDperson = rs.getInt("IDperson");
            c.fullName = rs.getString("firstName") + " " + rs.getString("lastName");
            c.email = rs.getString("email");
            c.paidTickets = rs.getInt("paidTickets");
            return c;
        });
    }

    private List<TopActor> findTop5Actors() {
        return jdbc.query("""
            SELECT
              p.IDperson,
              p.firstName,
              p.lastName,
              p.email,
              (SELECT COUNT(*)
               FROM ActorsPerformances ap
               WHERE ap.IDactor = p.IDperson
              ) AS performancesCount
            FROM Persons p
            WHERE p.accountType = 'ACTOR'
            ORDER BY performancesCount DESC, p.lastName ASC, p.firstName ASC
            LIMIT 5
        """, (rs, rn) -> {
            TopActor a = new TopActor();
            a.IDperson = rs.getInt("IDperson");
            a.fullName = rs.getString("firstName") + " " + rs.getString("lastName");
            a.email = rs.getString("email");
            a.performancesCount = rs.getInt("performancesCount");
            return a;
        });
    }

    // email generation for actors and admin accounts
    private String generateUniqueEmail(String firstName, String lastName, String domain) {
        String fn = slug(firstName);
        String ln = slug(lastName);

        if (fn.isBlank()) fn = "user";
        if (ln.isBlank()) ln = "x";

        String base = fn + "." + ln;
        String candidate = base + domain;

        Integer exists = jdbc.queryForObject("SELECT COUNT(*) FROM Persons WHERE email = ?", Integer.class, candidate);
        if (exists != null && exists == 0) return candidate;

        for (int i = 2; i <= 200; i++) {
            candidate = base + i + domain;
            exists = jdbc.queryForObject("SELECT COUNT(*) FROM Persons WHERE email = ?", Integer.class, candidate);
            if (exists != null && exists == 0) return candidate;
        }

        return base + System.currentTimeMillis() + domain;
    }

    private String slug(String s) {
        if (s == null) return "";
        String norm = Normalizer.normalize(s.trim(), Normalizer.Form.NFD);
        norm = norm.replaceAll("\\p{M}+", "");
        norm = norm.replaceAll("[^A-Za-z]", "");
        return norm.toLowerCase();
    }

    // session helpers
    private void addCommon(Model model, HttpSession session) {
        boolean loggedIn = session.getAttribute("personId") != null;
        model.addAttribute("loggedIn", loggedIn);
        model.addAttribute("accountType", session.getAttribute("accountType"));
        model.addAttribute("accountName", session.getAttribute("accountName"));
    }

    private boolean isLoggedIn(HttpSession session) {
        return session.getAttribute("personId") != null;
    }

    private boolean hasRole(HttpSession session, String role) {
        Object r = session.getAttribute("accountType");
        return r != null && role.equals(r.toString());
    }

    private String decodePlus(String s) {
        return s.replace('+', ' ');
    }

    private int safeInt(Integer v) {
        return v == null ? 0 : v;
    }

    private static String enc(String msg) {
        return URLEncoder.encode(msg, StandardCharsets.UTF_8);
    }

    private static String placeholders(int n) {
        return String.join(",", Collections.nCopies(n, "?"));
    }

    private static Object[] concatArgs(Object first, List<Integer> rest) {
        Object[] args = new Object[1 + rest.size()];
        args[0] = first;
        for (int i = 0; i < rest.size(); i++) args[i + 1] = rest.get(i);
        return args;
    }

    public static class HallView {
        public int IDhall;
        public int capacity;
        public int rows;
        public int cols;

        public int getIDhall() { return IDhall; }
        public int getCapacity() { return capacity; }
        public int getRows() { return rows; }
        public int getCols() { return cols; }
    }

    public static class PlayView {
        public int IDplays;
        public int IDhall;
        public String title;
        public String start;
        public int durationMin;
        public String status;
        public String ageRating;

        public int getIDplays() { return IDplays; }
        public int getIDhall() { return IDhall; }
        public String getTitle() { return title; }
        public String getStart() { return start; }
        public int getDurationMin() { return durationMin; }
        public String getStatus() { return status; }
        public String getAgeRating() { return ageRating; }
    }

    public static class PlayPick {
        public int IDplays;
        public String title;
        public String start;
        public String status;

        public int getIDplays() { return IDplays; }
        public String getTitle() { return title; }
        public String getStart() { return start; }
        public String getStatus() { return status; }
    }

    public static class ActorView {
        public int IDperson;
        public String fullName;
        public String email;

        public int getIDperson() { return IDperson; }
        public String getFullName() { return fullName; }
        public String getEmail() { return email; }
    }

    public static class TicketAdminView {
        public int IDticket;
        public String playTitle;
        public String playStart;
        public int seatNumber;
        public String customerEmail;
        public String status;
        public double discount;

        public int getIDticket() { return IDticket; }
        public String getPlayTitle() { return playTitle; }
        public String getPlayStart() { return playStart; }
        public int getSeatNumber() { return seatNumber; }
        public String getCustomerEmail() { return customerEmail; }
        public String getStatus() { return status; }
        public double getDiscount() { return discount; }
    }

    public static class StatGroup {
        public String title;
        public int durationMin;
        public int playsCount;
        public int paidTickets;

        public String getTitle() { return title; }
        public int getDurationMin() { return durationMin; }
        public int getPlaysCount() { return playsCount; }
        public int getPaidTickets() { return paidTickets; }
    }

    public static class CustomerRow {
        public int IDperson;
        public String fullName;
        public String email;
        public String phone;
        public String createdAt;
        public int loyaltyPoints;
        public int totalTicketsBought;

        public int getIDperson() { return IDperson; }
        public String getFullName() { return fullName; }
        public String getEmail() { return email; }
        public String getPhone() { return phone; }
        public String getCreatedAt() { return createdAt; }
        public int getLoyaltyPoints() { return loyaltyPoints; }
        public int getTotalTicketsBought() { return totalTicketsBought; }
    }

    public static class ActorRow {
        public int IDperson;
        public String fullName;
        public String email;
        public String phone;
        public String hireDate;
        public Double feePerPerformance;

        public int getIDperson() { return IDperson; }
        public String getFullName() { return fullName; }
        public String getEmail() { return email; }
        public String getPhone() { return phone; }
        public String getHireDate() { return hireDate; }
        public Double getFeePerPerformance() { return feePerPerformance; }
    }

    public static class AdminRow {
        public int IDperson;
        public String fullName;
        public String email;
        public String phone;

        public int getIDperson() { return IDperson; }
        public String getFullName() { return fullName; }
        public String getEmail() { return email; }
        public String getPhone() { return phone; }
    }

    public static class TopCustomer {
        public int IDperson;
        public String fullName;
        public String email;
        public int paidTickets;

        public int getIDperson() { return IDperson; }
        public String getFullName() { return fullName; }
        public String getEmail() { return email; }
        public int getPaidTickets() { return paidTickets; }
    }

    public static class TopActor {
        public int IDperson;
        public String fullName;
        public String email;
        public int performancesCount;

        public int getIDperson() { return IDperson; }
        public String getFullName() { return fullName; }
        public String getEmail() { return email; }
        public int getPerformancesCount() { return performancesCount; }
    }
}
