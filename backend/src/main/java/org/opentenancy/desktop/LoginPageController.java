package org.opentenancy.desktop;

import java.net.URI;
import java.util.Locale;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Profile;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.RememberMeAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.savedrequest.HttpSessionRequestCache;
import org.springframework.security.web.savedrequest.SavedRequest;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.util.HtmlUtils;

/**
 * The login page of the desktop app (requirement 100), in the language the frontend asked for ({@code ui_locales}
 * of the authorization request, as for Keycloak in requirement 087) or else the browser's.
 */
@Controller
@Profile("desktop")
class LoginPageController {

    /** The product name, the same in every language (decision 314). */
    private static final String PRODUCT = "OpenTenancy";

    private static final Map<String, Map<String, String>> TEXTS = Map.of(
            "de", Map.of(
                    "title", "Anmelden",
                    "subtitle", "Hausverwaltung für Vermieter",
                    "login", "E-Mail-Adresse",
                    "password", "Passwort",
                    "remember", "Auf diesem Computer angemeldet bleiben",
                    "submit", "Anmelden",
                    "error", "E-Mail-Adresse oder Passwort ist falsch.",
                    "locked", "Zu viele Versuche. Bitte warten Sie fünf Minuten.",
                    "disabled", "Dieser Benutzer ist deaktiviert.",
                    "logout", "Sie sind abgemeldet."),
            "en", Map.of(
                    "title", "Log in",
                    "subtitle", "Property management for landlords",
                    "login", "Email address",
                    "password", "Password",
                    "remember", "Stay logged in on this computer",
                    "submit", "Log in",
                    "error", "Email address or password is wrong.",
                    "locked", "Too many attempts. Please wait five minutes.",
                    "disabled", "This user is deactivated.",
                    "logout", "You are logged out."));

    private final HttpSessionRequestCache requests = new HttpSessionRequestCache();
    private final HttpSessionSecurityContextRepository contexts = new HttpSessionSecurityContextRepository();

    @GetMapping(value = "/login", produces = MediaType.TEXT_HTML_VALUE)
    ResponseEntity<String> login(HttpServletRequest request, HttpServletResponse response, CsrfToken csrf) {
        // Logged in by the "stay logged in" cookie: back to the request that led here.
        SavedRequest saved = requests.getRequest(request, response);
        Authentication current = SecurityContextHolder.getContext().getAuthentication();
        if (saved != null && current instanceof RememberMeAuthenticationToken remembered) {
            // The authorization endpoint accepts no remember-me authentication; the session gets the same login as
            // after typing the password (subject and the password factor of the cookie).
            SecurityContext context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(remembered.getName(), null,
                    remembered.getAuthorities()));
            SecurityContextHolder.setContext(context);
            contexts.saveContext(context, request, response);
            return ResponseEntity.status(HttpStatus.FOUND).location(URI.create(saved.getRedirectUrl())).build();
        }
        Map<String, String> t = TEXTS.get(language(request, response));
        String message = message(request, t);
        String html = """
                <!doctype html>
                <html lang="%s">
                <head>
                  <meta charset="utf-8">
                  <meta name="viewport" content="width=device-width, initial-scale=1">
                  <title>%s – %s</title>
                  <link rel="stylesheet" href="login/assets/login.css">
                  <script src="login/assets/daytime.js"></script>
                </head>
                <body>
                  <header><img src="login/assets/logo.svg" alt=""><span>%s</span><small>%s</small></header>
                  <main>
                    <h1>%s</h1>
                    %s
                    <form method="post" action="login">
                      <input type="hidden" name="%s" value="%s">
                      <label>%s<input type="text" name="username" id="username" autocomplete="username" required autofocus></label>
                      <label>%s<input type="password" name="password" id="password" autocomplete="current-password" required></label>
                      <label class="remember"><input type="checkbox" name="remember" id="remember" value="true">%s</label>
                      <button type="submit" id="login">%s</button>
                    </form>
                  </main>
                </body>
                </html>
                """.formatted(t == TEXTS.get("de") ? "de" : "en", e(t.get("title")), PRODUCT,
                PRODUCT, e(t.get("subtitle")), e(t.get("title")), message, e(csrf.getParameterName()), e(csrf.getToken()),
                e(t.get("login")), e(t.get("password")), e(t.get("remember")), e(t.get("submit")));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.TEXT_HTML).body(html);
    }

    private static String message(HttpServletRequest request, Map<String, String> t) {
        for (String key : new String[] {"error", "locked", "disabled"}) {
            if (request.getParameter(key) != null) {
                return "<p class=\"message error\" role=\"alert\" id=\"message\">" + e(t.get(key)) + "</p>";
            }
        }
        if (request.getParameter("logout") != null) {
            return "<p class=\"message\" role=\"status\" id=\"message\">" + e(t.get("logout")) + "</p>";
        }
        return "";
    }

    private String language(HttpServletRequest request, HttpServletResponse response) {
        SavedRequest saved = requests.getRequest(request, response);
        String[] asked = saved == null ? null : saved.getParameterValues("ui_locales");
        String wanted = asked != null && asked.length > 0 ? asked[0] : request.getLocale().getLanguage();
        return wanted != null && wanted.toLowerCase(Locale.ROOT).startsWith("de") ? "de" : "en";
    }

    private static String e(String text) {
        return HtmlUtils.htmlEscape(text);
    }
}
