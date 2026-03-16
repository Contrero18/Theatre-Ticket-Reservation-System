/**
 * Clasa pentru gestionarea paginii principale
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

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Controller
public class TeatruController {

    private final JdbcTemplate jdbc;

    public TeatruController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/")
    public String home(Model model, HttpSession session) {
        addCommon(model, session);

        model.addAttribute("plays", findAllPlays());

        // favorites saved
        @SuppressWarnings("unchecked")
        Set<Integer> fav = (Set<Integer>) session.getAttribute("favoritesPlayIds");
        if (fav == null) fav = new LinkedHashSet<>();
        model.addAttribute("favoritePlayIds", fav);

        return "index";
    }

    // data used in navbar
    private void addCommon(Model model, HttpSession session) {
        boolean loggedIn = session.getAttribute("personId") != null;
        model.addAttribute("loggedIn", loggedIn);
        model.addAttribute("accountType", session.getAttribute("accountType"));
        model.addAttribute("accountName", session.getAttribute("accountName"));
    }

    // read plays from DB
    private List<PlayView> findAllPlays() {
        final String sql = """
            SELECT IDplays, IDhall, title, start, durationMin, status, ageRating
            FROM Plays
            ORDER BY start ASC
        """;

        return jdbc.query(sql, (rs, rowNum) -> {
            PlayView p = new PlayView();
            p.setIDplays(rs.getInt("IDplays"));
            p.setIDhall(rs.getInt("IDhall"));
            p.setTitle(rs.getString("title"));
            p.setStart(rs.getString("start"));
            p.setDurationMin(rs.getInt("durationMin"));
            p.setStatus(rs.getString("status"));
            p.setAgeRating(rs.getString("ageRating"));
            return p;
        });
    }

    public static class PlayView {
        private int IDplays;
        private int IDhall;
        private String title;
        private String start;
        private int durationMin;
        private String status;
        private String ageRating;

        public int getIDplays() { return IDplays; }
        public void setIDplays(int IDplays) { this.IDplays = IDplays; }
        public int getIDhall() { return IDhall; }
        public void setIDhall(int IDhall) { this.IDhall = IDhall; }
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
    }
}
