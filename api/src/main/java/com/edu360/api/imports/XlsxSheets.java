package com.edu360.api.imports;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DataValidation;
import org.apache.poi.ss.usermodel.DataValidationHelper;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddressList;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import com.edu360.api.exception.BusinessRuleViolationException;

/**
 * WHAT: writes an import template as a real Excel file and reads an uploaded one back into plain text rows.
 * HOW: every column is formatted as Text, so Excel never turns +919876543210 into 9.19877E+11 or rewrites dates;
 * choice columns get a dropdown; an "Instructions" sheet explains each column. Reading uses the value as shown, and
 * real date cells become YYYY-MM-DD. Size and row limits stop oversized files before they reach the row checks.
 * WHY: CSV files opened in Excel corrupted mobile numbers and dates (decision 2026-12-07: .xlsx via Apache POI).
 */
public final class XlsxSheets {
    public static final int MAX_BYTES = 5 * 1024 * 1024;
    public static final int MAX_ROWS = 5000;
    private static final int TEMPLATE_ROWS = 1000;

    /** One column of a template: header, whether it is required, a note, and the allowed values (empty = free text). */
    public record Column(String header, boolean required, String note, List<String> choices) {}

    private XlsxSheets() {}

    /** The staff wording of the instructions sheet (kept for the staff template). */
    private static final List<String> STAFF_INTRO = List.of(
            "How to fill this file",
            "1. One person per row, from row 2. Keep the header row as it is.",
            "2. Orange columns are required. Grey columns are optional: leave them empty if you do not know.",
            "3. Dates as YYYY-MM-DD (for example 2026-06-01). Mobiles with country code (for example +919876543210).",
            "4. Use the dropdowns where a column has one.",
            "5. Salary and bank details are not in this file. Add them on each staff page; they need approval.",
            "");

    public static byte[] template(String sheetName, List<Column> columns, List<List<String>> samples) {
        return template(sheetName, STAFF_INTRO, columns, samples);
    }

    /** Like {@link #template(String, List, List)}, with the lines shown above the column list on the Instructions sheet. */
    public static byte[] template(String sheetName, List<String> intro, List<Column> columns, List<List<String>> samples) {
        try (XSSFWorkbook book = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = book.createSheet(sheetName);
            CellStyle text = book.createCellStyle();
            text.setDataFormat(book.createDataFormat().getFormat("@"));
            CellStyle required = headerStyle(book, IndexedColors.LIGHT_ORANGE);
            CellStyle optional = headerStyle(book, IndexedColors.GREY_25_PERCENT);

            var drawing = sheet.createDrawingPatriarch();
            var factory = book.getCreationHelper();
            Row header = sheet.createRow(0);
            for (int c = 0; c < columns.size(); c++) {
                Column column = columns.get(c);
                Cell cell = header.createCell(c);
                cell.setCellValue(column.header());
                cell.setCellStyle(column.required() ? required : optional);
                // Hover note on the header, so the rule travels with the column.
                var anchor = factory.createClientAnchor();
                anchor.setCol1(c);
                anchor.setCol2(c + 3);
                anchor.setRow1(0);
                anchor.setRow2(3);
                var comment = drawing.createCellComment(anchor);
                comment.setString(factory.createRichTextString(column.required()
                        ? "REQUIRED: every row must fill this."
                        : "Optional: can be left empty and filled later."));
                cell.setCellComment(comment);
                sheet.setDefaultColumnStyle(c, text);
                sheet.setColumnWidth(c, Math.min(60, Math.max(14, column.header().length() + 4)) * 256);
            }
            for (int r = 0; r < samples.size(); r++) {
                Row row = sheet.createRow(r + 1);
                List<String> values = samples.get(r);
                for (int c = 0; c < values.size() && c < columns.size(); c++) {
                    Cell cell = row.createCell(c, CellType.STRING);
                    cell.setCellStyle(text);
                    cell.setCellValue(values.get(c));
                }
            }
            sheet.createFreezePane(0, 1);

            DataValidationHelper helper = sheet.getDataValidationHelper();
            for (int c = 0; c < columns.size(); c++) {
                List<String> choices = columns.get(c).choices();
                if (choices == null || choices.isEmpty()) continue;
                DataValidation rule = helper.createValidation(
                        helper.createExplicitListConstraint(choices.toArray(String[]::new)),
                        new CellRangeAddressList(1, TEMPLATE_ROWS, c, c));
                rule.setShowErrorBox(true);
                rule.createErrorBox("Choose from the list", "Pick one of the values in the dropdown.");
                sheet.addValidationData(rule);
            }

            Sheet help = book.createSheet("Instructions");
            int r = 0;
            for (String line : intro) help.createRow(r++).createCell(0).setCellValue(line);
            help.createRow(r++).createCell(0).setCellValue(
                    "ORANGE heading = REQUIRED: a row without it is refused. GREY heading = optional: you can leave it empty and add it later.");
            help.createRow(r++).createCell(0).setCellValue("");
            Row titles = help.createRow(r++);
            titles.createCell(0).setCellValue("Column");
            titles.createCell(1).setCellValue("Required");
            titles.createCell(2).setCellValue("What to enter");
            titles.getCell(0).setCellStyle(optional);
            titles.getCell(1).setCellStyle(optional);
            titles.getCell(2).setCellStyle(optional);
            for (Column column : columns) {
                Row line = help.createRow(r++);
                line.createCell(0).setCellValue(column.header());
                line.createCell(1).setCellValue(column.required() ? "REQUIRED" : "Optional (fill later)");
                if (column.required()) line.getCell(1).setCellStyle(required);
                line.createCell(2).setCellValue(column.note());
            }
            help.setColumnWidth(0, 32 * 256);
            help.setColumnWidth(1, 22 * 256);
            help.setColumnWidth(2, 90 * 256);
            book.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Could not build the Excel template", e);
        }
    }

    /** The first sheet as text rows, as the person sees them. Empty trailing cells are kept as "". */
    public static List<List<String>> read(byte[] bytes) {
        if (bytes == null || bytes.length == 0)
            throw new BusinessRuleViolationException("EMPTY_IMPORT_FILE", "Choose a file before checking it.");
        if (bytes.length > MAX_BYTES)
            throw new BusinessRuleViolationException("IMPORT_FILE_TOO_LARGE", "The file is larger than 5 MB. Split it into smaller files.");
        try (Workbook book = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            Sheet sheet = book.getSheetAt(0);
            if (sheet.getLastRowNum() > MAX_ROWS)
                throw new BusinessRuleViolationException("IMPORT_TOO_MANY_ROWS", "A file can have at most " + MAX_ROWS + " rows. Split it into smaller files.");
            DataFormatter formatter = new DataFormatter();
            Row header = sheet.getRow(0);
            int width = header == null ? 0 : Math.max(0, header.getLastCellNum());
            List<List<String>> rows = new ArrayList<>();
            for (int r = 0; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                List<String> cells = new ArrayList<>(width);
                for (int c = 0; c < width; c++) cells.add(row == null ? "" : value(row.getCell(c), formatter));
                rows.add(cells);
            }
            return rows;
        } catch (BusinessRuleViolationException e) {
            throw e;
        } catch (Exception e) {
            throw new BusinessRuleViolationException("IMPORT_FILE_UNREADABLE",
                    "This file could not be read as an Excel (.xlsx) file. Download the template again and copy your rows into it.");
        }
    }

    /** Rows back to CSV text, so the stored import source and the existing CSV row checks stay one path. */
    public static String toCsv(List<List<String>> rows) {
        StringBuilder csv = new StringBuilder();
        for (List<String> row : rows) {
            for (int c = 0; c < row.size(); c++) {
                if (c > 0) csv.append(',');
                String v = row.get(c) == null ? "" : row.get(c);
                if (v.contains(",") || v.contains("\"") || v.contains("\n") || v.contains("\r"))
                    v = '"' + v.replace("\"", "\"\"") + '"';
                csv.append(v);
            }
            csv.append('\n');
        }
        return csv.toString();
    }

    /** Is this an .xlsx file (a zip starting with "PK")? */
    public static boolean looksLikeXlsx(byte[] bytes) {
        return bytes != null && bytes.length > 4 && bytes[0] == 'P' && bytes[1] == 'K';
    }

    private static String value(Cell cell, DataFormatter formatter) {
        if (cell == null) return "";
        CellType type = cell.getCellType() == CellType.FORMULA ? cell.getCachedFormulaResultType() : cell.getCellType();
        if (type == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell))
            return cell.getLocalDateTimeCellValue().toLocalDate().format(DateTimeFormatter.ISO_LOCAL_DATE);
        if (type == CellType.NUMERIC) {
            double d = cell.getNumericCellValue();
            // A mobile typed into a non-text cell: show all digits, never 9.19877E+11.
            if (d == Math.rint(d) && Math.abs(d) < 1e15) return String.valueOf((long) d);
            return java.math.BigDecimal.valueOf(d).stripTrailingZeros().toPlainString();
        }
        return formatter.formatCellValue(cell).trim();
    }

    private static CellStyle headerStyle(Workbook book, IndexedColors color) {
        CellStyle style = book.createCellStyle();
        Font bold = book.createFont();
        bold.setBold(true);
        style.setFont(bold);
        style.setFillForegroundColor(color.getIndex());
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        style.setDataFormat(book.createDataFormat().getFormat("@"));
        return style;
    }
}
