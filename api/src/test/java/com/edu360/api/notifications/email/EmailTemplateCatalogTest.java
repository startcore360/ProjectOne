package com.edu360.api.notifications.email;
import static org.assertj.core.api.Assertions.assertThat;import java.util.Map;import org.junit.jupiter.api.Test;
class EmailTemplateCatalogTest {
 private final EmailTemplateCatalog templates=new EmailTemplateCatalog();
 @Test void welcomeTemplateHasAdminHandoffAndNoPassword(){EmailMessage m=templates.render("x@example.test","WELCOME_NEW_USER",Map.of("displayName","Asha","institutionName","College"));assertThat(m.textBody()).contains("Your Admin will share your sign-in details").doesNotContain("temporaryPassword","password:");assertThat(m.htmlBody()).contains("Your Admin will share your sign-in details").doesNotContain("temporaryPassword","password:");}
 @Test void passwordResetTemplateHasNoCredentialValue(){EmailMessage m=templates.render("x@example.test","PASSWORD_RESET",Map.of("displayName","Asha"));assertThat(m.textBody()).contains("Your password has been reset","Admin will share").doesNotContain("temporaryPassword");}
}
