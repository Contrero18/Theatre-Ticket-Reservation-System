/**
 * Clasa pentru gestionarea autentificarii si inregistrarii utilizatorilor.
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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

@Controller
public class AuthController {

    private final JdbcTemplate jdbc;

    // checks
    private static final Pattern NAME  = Pattern.compile("^[A-Z][a-zA-Z]*$");
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    private static final Pattern PHONE = Pattern.compile("^\\+40-\\d{3}-\\d{3}-\\d{3}$");

    public AuthController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // login page
    @GetMapping("/login")
    public String loginPage(Model model,
                            HttpSession session,
                            @RequestParam(required = false) String error,
                            @RequestParam(required = false) String info) {

        addCommon(model, session);

        if (error != null) model.addAttribute("error", decodePlus(error));
        if (info != null) model.addAttribute("info", decodePlus(info));

        return "login";
    }

    // login submit
    @PostMapping("/login")
    public String doLogin(@RequestParam String email,
                          @RequestParam String password,
                          HttpSession session) {

        PersonAuth auth = findPersonByEmail(email);
        if (auth == null) return "redirect:/login?error=Email+not+found.";

        if (auth.password == null || !auth.password.equals(password)) {
            return "redirect:/login?error=Wrong+password.";
        }

        if ("CUSTOMER".equals(auth.accountType) && !existsCustomer(auth.personId)) {
            return "redirect:/login?error=Customer+profile+missing.";
        }

        if ("ACTOR".equals(auth.accountType) && !existsActor(auth.personId)) {
            return "redirect:/login?error=Actor+profile+missing.";
        }

        session.setAttribute("personId", auth.personId);
        session.setAttribute("accountType", auth.accountType);
        session.setAttribute("accountName", auth.firstName + " " + auth.lastName);

        return switch (auth.accountType) {
            case "CUSTOMER" -> "redirect:/";
            case "RECEPTIONIST" -> "redirect:/receptionist";
            case "ACTOR" -> "redirect:/actor";
            case "ADMIN" -> "redirect:/admin";
            default -> "redirect:/";
        };
    }

    // logout and clear session
    @PostMapping("/logout")
    public String logout(HttpSession session) {
        session.invalidate();
        return "redirect:/login?info=Logged+out.";
    }

    // register page for customer
    @GetMapping("/register")
    public String registerPage(Model model, HttpSession session) {
        addCommon(model, session);

        model.addAttribute("errors", List.of());
        model.addAttribute("firstName", "");
        model.addAttribute("lastName", "");
        model.addAttribute("email", "");
        model.addAttribute("phone", "");

        return "register";
    }

    // register submit for customer
    @PostMapping("/register")
    @Transactional
    public String doRegisterCustomer(@RequestParam String firstName,
                                     @RequestParam String lastName,
                                     @RequestParam String email,
                                     @RequestParam String password,
                                     @RequestParam String confirmPassword,
                                     @RequestParam(required = false) String phone,
                                     Model model,
                                     HttpSession session) {

        addCommon(model, session);

        String fn = safeTrim(firstName);
        String ln = safeTrim(lastName);
        String em = safeTrim(email).toLowerCase();
        String ph = safeTrim(phone);

        model.addAttribute("firstName", fn);
        model.addAttribute("lastName", ln);
        model.addAttribute("email", em);
        model.addAttribute("phone", ph);

        List<String> errors = new ArrayList<>();

        if (fn.isBlank()) {
            errors.add("First name is required.");
        } else if (!NAME.matcher(fn).matches()) {
            errors.add("First name must start with a capital letter and contain only letters.");
        }

        if (ln.isBlank()) {
            errors.add("Last name is required.");
        } else if (!NAME.matcher(ln).matches()) {
            errors.add("Last name must start with a capital letter and contain only letters.");
        }

        if (em.isBlank()) {
            errors.add("Email is required.");
        } else if (!EMAIL.matcher(em).matches()) {
            errors.add("Email format is not valid.");
        } else if (findPersonByEmail(em) != null) {
            errors.add("This email is already used.");
        }

        if (!ph.isBlank() && !PHONE.matcher(ph).matches()) {
            errors.add("Phone format is not valid.");
        }

        errors.addAll(validatePassword(password));

        if (confirmPassword == null || confirmPassword.isBlank()) {
            errors.add("Confirm password is required.");
        } else if (!password.equals(confirmPassword)) {
            errors.add("Passwords do not match.");
        }

        if (!errors.isEmpty()) {
            model.addAttribute("errors", errors);
            return "register";
        }

        try {
            jdbc.update("""
                INSERT INTO Persons(firstName, lastName, email, phone, accountType, password)
                VALUES (?, ?, ?, ?, 'CUSTOMER', ?)
            """, fn, ln, em, ph.isBlank() ? null : ph, password);

            Integer newId = jdbc.queryForObject("SELECT last_insert_rowid()", Integer.class);
            if (newId == null) {
                model.addAttribute("errors", List.of("Registration failed. Please try again."));
                return "register";
            }

            jdbc.update("""
                INSERT INTO Customers(IDperson, loyaltyPoints, totalTicketsBought)
                VALUES (?, 0, 0)
            """, newId);

            return "redirect:/login?info=Account+created.";
        } catch (Exception ex) {
            model.addAttribute("errors", List.of("Registration failed. Please try again."));
            return "register";
        }
    }

    // delete current account
    @PostMapping("/account/delete")
    @Transactional
    public String deleteAccount(HttpSession session) {
        if (!isLoggedIn(session)) return "redirect:/login?error=Please+login+first.";

        int personId = (int) session.getAttribute("personId");
        String accountType = String.valueOf(session.getAttribute("accountType"));

        if ("ADMIN".equals(accountType)) {
            return "redirect:/?error=Admin+accounts+cannot+be+deleted.";
        }

        jdbc.update("DELETE FROM Tickets WHERE IDCustomer = ?", personId);
        jdbc.update("DELETE FROM Customers WHERE IDperson = ?", personId);
        jdbc.update("DELETE FROM Actors WHERE IDperson = ?", personId);
        jdbc.update("DELETE FROM Persons WHERE IDperson = ?", personId);

        session.invalidate();
        return "redirect:/login?info=Account+deleted.";
    }

    // values for navbar
    private void addCommon(Model model, HttpSession session) {
        boolean loggedIn = session.getAttribute("personId") != null;
        model.addAttribute("loggedIn", loggedIn);
        model.addAttribute("accountType", session.getAttribute("accountType"));
        model.addAttribute("accountName", session.getAttribute("accountName"));
    }

    private boolean isLoggedIn(HttpSession session) {
        return session.getAttribute("personId") != null;
    }

    private boolean existsCustomer(int personId) {
        Integer cnt = jdbc.queryForObject("SELECT COUNT(*) FROM Customers WHERE IDperson = ?", Integer.class, personId);
        return cnt != null && cnt > 0;
    }

    private boolean existsActor(int personId) {
        Integer cnt = jdbc.queryForObject("SELECT COUNT(*) FROM Actors WHERE IDperson = ?", Integer.class, personId);
        return cnt != null && cnt > 0;
    }

    private PersonAuth findPersonByEmail(String email) {
        if (email == null) return null;

        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT IDperson, accountType, firstName, lastName, password FROM Persons WHERE email = ?",
                email.trim()
        );

        if (rows.isEmpty()) return null;

        Map<String, Object> r = rows.get(0);

        int id = ((Number) r.get("IDperson")).intValue();
        String type = String.valueOf(r.get("accountType"));
        String fn = String.valueOf(r.get("firstName"));
        String ln = String.valueOf(r.get("lastName"));
        String pw = r.get("password") == null ? null : String.valueOf(r.get("password"));

        return new PersonAuth(id, type, fn, ln, pw);
    }

    private static String safeTrim(String s) {
        return s == null ? "" : s.trim();
    }

    private static List<String> validatePassword(String password) {
        List<String> errs = new ArrayList<>();
        if (password == null) password = "";

        if (password.length() < 8) errs.add("Password must be at least 8 characters long.");
        if (!password.chars().anyMatch(Character::isUpperCase)) errs.add("Password must contain an uppercase letter.");
        if (!password.chars().anyMatch(Character::isDigit)) errs.add("Password must contain a number.");
        if (password.chars().noneMatch(ch -> !Character.isLetterOrDigit(ch))) {
            errs.add("Password must contain a special character.");
        }

        return errs;
    }

    private static class PersonAuth {
        int personId;
        String accountType;
        String firstName;
        String lastName;
        String password;

        PersonAuth(int personId, String accountType, String firstName, String lastName, String password) {
            this.personId = personId;
            this.accountType = accountType;
            this.firstName = firstName;
            this.lastName = lastName;
            this.password = password;
        }
    }

    private String decodePlus(String s) {
        return s.replace('+', ' ');
    }
}
