package com.edu360.api.notifications.email;
import java.util.Map;import org.springframework.stereotype.Component;
@Component
public class EmailTemplateCatalog {
 public EmailMessage render(String recipient,String template,Map<String,Object> fields){
  String name=value(fields,"displayName","there"),institution=value(fields,"institutionName","EDU 360");
  if("WELCOME_NEW_USER".equals(template)){String text="Hello "+name+",\n\nYour account at "+institution+" has been created. Your Admin will share your sign-in details with you. For help, contact your Admin or EDU 360 support.";String html="<p>Hello "+escape(name)+",</p><p>Your account at "+escape(institution)+" has been created. Your Admin will share your sign-in details with you.</p><p>For help, contact your Admin or EDU 360 support.</p>";return new EmailMessage(recipient,template,"Your EDU 360 account is ready",text,html);}
  if("PASSWORD_RESET".equals(template)){String text="Hello "+name+",\n\nYour password has been reset. Your Admin will share your updated sign-in details securely. Contact your Admin if you did not request this.";String html="<p>Hello "+escape(name)+",</p><p>Your password has been reset. Your Admin will share your updated sign-in details securely.</p><p>Contact your Admin if you did not request this.</p>";return new EmailMessage(recipient,template,"Your EDU 360 password was reset",text,html);}
  throw new IllegalArgumentException("Unsupported email template.");
 }
 private String value(Map<String,Object> f,String k,String d){Object v=f==null?null:f.get(k);return v==null||v.toString().isBlank()?d:v.toString();}
 private String escape(String s){return s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;").replace("'","&#39;");}
}
