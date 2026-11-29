package com.edu360.api.notifications.email;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;import org.springframework.stereotype.Component;
@Component @ConditionalOnMissingBean(EmailSender.class)
public class NoopEmailSender implements EmailSender {
 @Override public boolean isConfigured(){return false;}
 @Override public void send(EmailMessage message){throw new IllegalStateException("Email delivery is not configured.");}
}
