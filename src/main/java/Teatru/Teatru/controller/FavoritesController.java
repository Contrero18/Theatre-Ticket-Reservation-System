/**
 * Clasa pentru gestionarea listei de favorite
 * @author Buboaca Justin
 * @version Ianuarie 2026
 */


package Teatru.Teatru.controller;

import jakarta.servlet.http.HttpSession;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.stream.Collectors;

@Controller
public class FavoritesController {

    private final JdbcTemplate jdbc;
    private static final String KEY = "favoritesPlayIds";

    public FavoritesController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // favorites
    @SuppressWarnings("unchecked")
    public Set<Integer> getFavorites(HttpSession session) {
        Set<Integer> set = (Set<Integer>) session.getAttribute(KEY);
        if (set == null) {
            set = new LinkedHashSet<>();
            session.setAttribute(KEY, set);
        }
        return set;
    }

    // toggle favorite
    @PostMapping("/favorites/toggle")
    public String toggle(@RequestParam int playId,
                         HttpSession session,
                         @RequestHeader(value = "Referer", required = false) String ref) {

        Set<Integer> fav = getFavorites(session);

        if (fav.contains(playId)) {
            fav.remove(playId);
        } else {
            fav.add(playId);
        }

        if (ref != null) return "redirect:" + ref;
        return "redirect:/";
    }

    // the fragment used by the favorites modal
    @GetMapping("/favorites/fragment")
    public String fragment(HttpSession session, Model model) {
        Set<Integer> ids = getFavorites(session);
        model.addAttribute("favPlays", findPlaysByIds(ids));
        return "fragments/favorites :: list";
    }

    // load plays from database
    private List<FavPlayView> findPlaysByIds(Set<Integer> ids) {
        if (ids == null || ids.isEmpty()) return List.of();

        String placeholders = ids.stream().map(x -> "?").collect(Collectors.joining(","));
        String sql =
                "SELECT IDplays, title, start, status " +
                        "FROM Plays " +
                        "WHERE IDplays IN (" + placeholders + ")";

        Object[] args = ids.toArray();

        List<FavPlayView> list = jdbc.query(sql, (rs, rn) -> {
            FavPlayView v = new FavPlayView();
            v.id = rs.getInt("IDplays");
            v.title = rs.getString("title");
            v.start = rs.getString("start");
            v.status = rs.getString("status");
            return v;
        }, args);

        Map<Integer, FavPlayView> map = new HashMap<>();
        for (FavPlayView p : list) {
            map.put(p.id, p);
        }

        List<FavPlayView> ordered = new ArrayList<>();
        for (Integer id : ids) {
            FavPlayView p = map.get(id);
            if (p != null) ordered.add(p);
        }

        return ordered;
    }

    public static class FavPlayView {
        public int id;
        public String title;
        public String start;
        public String status;

        public int getId() { return id; }
        public String getTitle() { return title; }
        public String getStart() { return start; }
        public String getStatus() { return status; }
    }
}
