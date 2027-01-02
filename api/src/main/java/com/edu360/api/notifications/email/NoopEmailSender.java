package com.edu360.api.notifications.email;

import org.springframework.stereotype.Component;

/**
 * The placeholder email sender, used until a real provider is connected.
 *
 * WHY a plain @Component and not @ConditionalOnMissingBean: that condition is not reliable on a
 * component-scanned class (it runs before other beans exist), and when it skipped this class the
 * whole application failed to start with "No qualifying bean of type EmailSender". A plain bean
 * is always there, so the app always starts. Emails stay in the outbox, marked as not sent.
 *
 * HOW to connect a provider later: write a class that implements EmailSender and annotate it
 * with @Primary. Spring then uses it instead of this one; nothing else changes.
 */
@Component
public class NoopEmailSender implements EmailSender {
    @Override public boolean isConfigured() { return false; }

    @Override public void send(EmailMessage message) {
        throw new IllegalStateException("Email delivery is not configured.");
    }
}
