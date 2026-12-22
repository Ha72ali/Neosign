package com.neotecx.neosign.security;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class LoginRateLimitServiceTest {
    @Test void accountLimitAcrossAddresses() {
        var service = new LoginRateLimitService();
        for (int i=0;i<5;i++) assertTrue(service.allowLogin("ip"+i,"a@example.com"));
        assertFalse(service.allowLogin("other","a@example.com"));
        assertTrue(service.allowLogin("other","b@example.com"));
    }
    @Test void addressLimitAcrossAccounts() {
        var service = new LoginRateLimitService();
        for (int i=0;i<50;i++) assertTrue(service.allowLogin("ip","user"+i));
        assertFalse(service.allowLogin("ip","new"));
    }
}
