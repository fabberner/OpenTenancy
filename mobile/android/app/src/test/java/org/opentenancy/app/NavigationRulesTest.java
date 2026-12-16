package org.opentenancy.app;

import static org.junit.Assert.assertEquals;

import java.util.List;
import org.junit.Test;
import org.opentenancy.app.NavigationRules.Target;

/** The cases of mobile/test/navigation.spec.ts (requirement 120). */
public class NavigationRulesTest {

    private static final List<String> ALLOWED =
            List.of("https://nas.local:8443", "https://verwaltung.example.com", "https://login.example.com");

    private static void check(String url, Target expected) {
        assertEquals(url, expected, NavigationRules.classify(url, ALLOWED));
    }

    @Test
    public void installationsAndTheirLoginStayInTheApp() {
        check("https://nas.local:8443/tasks", Target.APP);
        check("https://verwaltung.example.com/portal", Target.APP);
        check("https://verwaltung.example.com:443/portal", Target.APP);
        check("https://login.example.com/realms/x/protocol/openid-connect/auth", Target.APP);
    }

    @Test
    public void otherAddressesOpenInTheSystem() {
        check("https://nas.local:9443/", Target.EXTERNAL);
        check("http://nas.local:8443/", Target.EXTERNAL);
        check("https://www.example.org/", Target.EXTERNAL);
        check("mailto:info@example.com", Target.EXTERNAL);
        check("tel:+49301234", Target.EXTERNAL);
        check("geo:0,0?q=Lindenstra%C3%9Fe%201%2C%2010115%20Berlin", Target.EXTERNAL);
        check("https://user@nas.local:8443/", Target.EXTERNAL);
    }

    @Test
    public void everythingElseIsBlocked() {
        check("file:///etc/passwd", Target.BLOCKED);
        check("javascript:alert(1)", Target.BLOCKED);
        check("intent://scan/#Intent;scheme=zxing;end", Target.BLOCKED);
        check("not a url", Target.BLOCKED);
    }
}
