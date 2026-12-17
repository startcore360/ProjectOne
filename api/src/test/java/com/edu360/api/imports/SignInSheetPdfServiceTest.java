package com.edu360.api.imports;
import static org.assertj.core.api.Assertions.assertThat;import java.time.LocalDate;import java.util.List;import org.apache.pdfbox.Loader;import org.apache.pdfbox.pdmodel.PDDocument;import org.apache.pdfbox.text.PDFTextStripper;import org.junit.jupiter.api.Test;
class SignInSheetPdfServiceTest {
 @Test void includesAllSuppliedPeopleAndRequiredFields()throws Exception{
  byte[] pdf=new SignInSheetPdfService().generate("Northbridge College",LocalDate.of(2026,11,29),List.of(new SignInSheetEntry("Asha Rao","TEACHER","asha@example.test","Temp-Asha-9"),new SignInSheetEntry("Arun Rao","STUDENT","ADM-204","Temp-Arun-7")));
  try(PDDocument doc=Loader.loadPDF(pdf)){String text=new PDFTextStripper().getText(doc);assertThat(text).contains("Northbridge College","2026-11-29","Asha Rao","TEACHER","asha@example.test","Temp-Asha-9","Arun Rao","STUDENT","ADM-204","Temp-Arun-7","You must change your password the first time you sign in","Confidential. Hand to the person only.");assertThat(text).doesNotContain("Unimported Person","outside@example.test");}
 }
}
