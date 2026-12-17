package com.edu360.api.notifications.email;
public interface EmailSender {boolean isConfigured();void send(EmailMessage message);}
