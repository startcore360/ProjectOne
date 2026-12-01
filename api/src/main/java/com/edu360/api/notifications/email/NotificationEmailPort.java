package com.edu360.api.notifications.email;
import java.util.UUID;
public interface NotificationEmailPort {boolean isConfigured();void enqueueWelcome(UUID tenantId,UUID actorId,String recipient,String displayName,String institutionName,String signInName);}
