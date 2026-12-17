package com.edu360.api.institution.dto;
import static org.assertj.core.api.Assertions.assertThat;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
class CreateSubjectRequestTest {
 @Test void mapsLegacyElectiveFlagToOptionalCategory(){var request=new CreateSubjectRequest("MATH","Mathematics",BigDecimal.ONE,true,null);assertThat(request.effectiveCategory()).isEqualTo("OPTIONAL");assertThat(request.effectiveIsElective()).isTrue();}
 @Test void languageCategoryIsNotAnElective(){var request=new CreateSubjectRequest("ENG","English Language",BigDecimal.ONE,false,"LANGUAGE");assertThat(request.effectiveCategory()).isEqualTo("LANGUAGE");assertThat(request.effectiveIsElective()).isFalse();}
 @Test void optionalCategoryKeepsLegacyElectiveFlagConsistent(){var request=new CreateSubjectRequest("ART","Art",BigDecimal.ONE,false,"OPTIONAL");assertThat(request.effectiveIsElective()).isTrue();}
}