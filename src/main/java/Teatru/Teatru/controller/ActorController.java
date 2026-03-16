/**
 * Clasa pentru functionalitatile actorului autentificat
 *
 * @author Buboaca Justin
 * @version Ianuarie 2026
 */


package Teatru.Teatru.controller;

import jakarta.servlet.http.HttpSession;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import java.util.List;

@Controller
public class ActorController {

    private final JdbcTemplate jdbc;

    public ActorController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // actor page
    @GetMapping("/actor")
    public String actorPage(HttpSession session, Model model) {
        if (!isLoggedIn(session)) return "redirect:/login?error=Please+login+first.";
        if (!hasRole(session, "ACTOR")) return "redirect:/login?error=Actor+access+required.";

        addCommon(model, session);

        int actorId = (int) session.getAttribute("personId");
        model.addAttribute("actorPlays", findPlaysForActor(actorId));

        return "actor";
    }

    // navbar values
    private void addCommon(Model model, HttpSession session) {
        boolean loggedIn = session.getAttribute("personId") != null;
        model.addAttribute("loggedIn", loggedIn);
        model.addAttribute("accountType", session.getAttribute("accountType"));
        model.addAttribute("accountName", session.getAttribute("accountName"));
    }

    // check if user is logged in
    private boolean isLoggedIn(HttpSession session) {
        return session.getAttribute("personId") != null;
    }

    // check role
    private boolean hasRole(HttpSession session, String role) {
        Object r = session.getAttribute("accountType");
        return r != null && role.equals(r.toString());
    }

    // all plays for the actor
    private List<ActorPlayView> findPlaysForActor(int actorId) {
        final String sql = """
            SELECT
              p.IDplays,
              p.title,
              p.start,
              p.durationMin,
              p.status,
              p.ageRating,
              p.IDhall
            FROM ActorsPerformances ap
            JOIN Plays p ON p.IDplays = ap.IDperformance
            WHERE ap.IDactor = ?
            ORDER BY p.start ASC
        """;

        return jdbc.query(sql, (rs, rowNum) -> {
            ActorPlayView v = new ActorPlayView();
            v.setIDplays(rs.getInt("IDplays"));
            v.setTitle(rs.getString("title"));
            v.setStart(rs.getString("start"));
            v.setDurationMin(rs.getInt("durationMin"));
            v.setStatus(rs.getString("status"));
            v.setAgeRating(rs.getString("ageRating"));
            v.setIDhall(rs.getInt("IDhall"));
            return v;
        }, actorId);
    }

    public static class ActorPlayView {
        private int IDplays;
        private String title;
        private String start;
        private int durationMin;
        private String status;
        private String ageRating;
        private int IDhall;

        public int getIDplays() { return IDplays; }
        public void setIDplays(int IDplays) { this.IDplays = IDplays; }

        public String getTitle() { return title; }
        public void setTitle(String title) { this.title = title; }

        public String getStart() { return start; }
        public void setStart(String start) { this.start = start; }

        public int getDurationMin() { return durationMin; }
        public void setDurationMin(int durationMin) { this.durationMin = durationMin; }

        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }

        public String getAgeRating() { return ageRating; }
        public void setAgeRating(String ageRating) { this.ageRating = ageRating; }

        public int getIDhall() { return IDhall; }
        public void setIDhall(int IDhall) { this.IDhall = IDhall; }
    }
}
