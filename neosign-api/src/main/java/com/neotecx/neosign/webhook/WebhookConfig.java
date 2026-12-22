package com.neotecx.neosign.webhook;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;

import com.neotecx.neosign.crypto.SecretCipher;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(WebhookProperties.class)
public class WebhookConfig {

    @Bean
    public SecretCipher webhookSecretCipher(
            @Value("${neosign.security.encryption-key:}") String encryptionKey) {
        return new SecretCipher(encryptionKey);
    }

    @Bean
    public WebhookUrlPolicy.HostResolver webhookHostResolver() {
        return WebhookUrlPolicy.systemResolver();
    }

    /** Uses the JVM default trust store. Redirects are never followed by {@link PinnedHttpPoster}. */
    @Bean
    public PinnedHttpPoster pinnedHttpPoster(WebhookProperties properties) throws java.security.GeneralSecurityException {
        SSLSocketFactory factory = SSLContext.getDefault().getSocketFactory();
        return new PinnedHttpPoster(factory,
            (int) properties.connectTimeoutMs(), (int) properties.responseTimeoutMs());
    }
}
