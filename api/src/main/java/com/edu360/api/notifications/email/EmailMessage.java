package com.edu360.api.notifications.email;
public record EmailMessage(String toAddress,String templateName,String subject,String textBody,String htmlBody){}
