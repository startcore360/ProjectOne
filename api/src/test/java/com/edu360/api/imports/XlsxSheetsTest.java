package com.edu360.api.imports;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.util.List;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import com.edu360.api.exception.BusinessRuleViolationException;

class XlsxSheetsTest {

    @Test
    void templateRoundTripKeepsMobileAndDateAsTyped() {
        List<XlsxSheets.Column> columns = List.of(
                new XlsxSheets.Column("fullName", true, "Name", List.of()),
                new XlsxSheets.Column("mobile", true, "Mobile", List.of()),
                new XlsxSheets.Column("gender", false, "Gender", List.of("FEMALE", "MALE")));
        byte[] file = XlsxSheets.template("Staff", columns, List.of(List.of("Asha Rao", "+919876543210", "FEMALE")));
        assertTrue(XlsxSheets.looksLikeXlsx(file));
        List<List<String>> rows = XlsxSheets.read(file);
        assertEquals(List.of("fullName", "mobile", "gender"), rows.get(0));
        assertEquals(List.of("Asha Rao", "+919876543210", "FEMALE"), rows.get(1));
    }

    @Test
    void numberAndDateCellsTypedByHandAreReadCorrectly() throws Exception {
        byte[] file;
        try (XSSFWorkbook book = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            var sheet = book.createSheet("Staff");
            var header = sheet.createRow(0);
            header.createCell(0).setCellValue("mobile");
            header.createCell(1).setCellValue("joiningDate");
            var row = sheet.createRow(1);
            row.createCell(0).setCellValue(919876543210d); // what Excel shows as 9.19877E+11
            var dateCell = row.createCell(1);
            dateCell.setCellValue(LocalDate.of(2026, 6, 1));
            var style = book.createCellStyle();
            style.setDataFormat(book.createDataFormat().getFormat("m/d/yyyy"));
            dateCell.setCellStyle(style);
            book.write(out);
            file = out.toByteArray();
        }
        assertEquals(List.of("919876543210", "2026-06-01"), XlsxSheets.read(file).get(1));
    }

    @Test
    void refusesAFileThatIsNotExcel() {
        var ex = assertThrows(BusinessRuleViolationException.class, () -> XlsxSheets.read("PK not really".getBytes()));
        assertEquals("IMPORT_FILE_UNREADABLE", ex.getErrorCode());
    }

    @Test
    void csvQuotesCommasAndQuotes() {
        assertEquals("a,\"b,c\",\"say \"\"hi\"\"\"\n", XlsxSheets.toCsv(List.of(List.of("a", "b,c", "say \"hi\""))));
    }
}
