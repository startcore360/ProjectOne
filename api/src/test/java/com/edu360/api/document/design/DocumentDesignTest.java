package com.edu360.api.document.design;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.imageio.ImageIO;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.client.j2se.BufferedImageLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.multi.GenericMultipleBarcodeReader;
import com.google.zxing.MultiFormatReader;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.junit.jupiter.api.Test;

import com.edu360.api.exception.BusinessRuleViolationException;

/** The reference ID card, ready-made designs, the PDF, and the checks before a design is saved. */
class DocumentDesignTest {
    private static final String REFERENCE = ReadyMadeDesigns.REFERENCE_SETTINGS;
    private static final String LINK = "https://my-school.edu360.example/verify/id-card?code=" + "Ab3_-".repeat(8) + "xyz";
    private static final String LONG_NAME = "Venkata Satyanarayana Lakshmi Narasimha Subrahmanyam Chandrasekharan";
    private final DocumentPrinter printer = new DocumentPrinter();

    private static DesignImage photo() {
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            BufferedImage image = new BufferedImage(60, 80, BufferedImage.TYPE_INT_RGB);
            for (int x = 0; x < 60; x++) for (int y = 0; y < 80; y++) image.setRGB(x, y, y < 40 ? 0xCC3333 : 0x3333CC);
            ImageIO.write(image, "png", output);
            return DesignImage.read(output.toByteArray(), 1400);
        } catch (java.io.IOException ex) { throw new java.io.UncheckedIOException(ex); }
    }

    private static DesignData data(String kind, Map<String, String> changes, DesignImage photo) {
        Map<String, String> fields = new HashMap<>(DesignFields.samples(kind, "STUDENT"));
        fields.putAll(changes);
        return new DesignData(fields, LINK, fields.getOrDefault("cardNumber", "CERT-1"), photo, null, Map.of(), false);
    }

    private BufferedImage pdfPage(ObjectNode design, DesignData data, int page, String saveAs) throws Exception {
        byte[] pdf = printer.toPdf(List.of(new DocumentPrinter.Job(design, data)));
        try (PDDocument document = Loader.loadPDF(pdf)) {
            BufferedImage image = new PDFRenderer(document).renderImageWithDPI(page, 300);
            // Set DESIGN_PICTURES=<folder> to look at the results.
            String folder = System.getenv("DESIGN_PICTURES");
            if (folder != null) {
                ImageIO.write(image, "png", new File(folder, saveAs + ".png"));
                Files.writeString(new File(folder, saveAs + ".svg").toPath(), printer.toSvg(new DocumentPrinter.Job(design, data), "x"));
            }
            return image;
        }
    }

    /** Every code a scanner finds. A phone sees a page at several distances, so smaller copies are tried as well. */
    private static List<String> codes(BufferedImage image) {
        var found = new java.util.LinkedHashSet<String>();
        for (double size : new double[] {1, 0.5, 0.33}) {
            BufferedImage copy = new BufferedImage((int) (image.getWidth() * size), (int) (image.getHeight() * size), BufferedImage.TYPE_INT_RGB);
            var pen = copy.createGraphics();
            pen.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            pen.drawImage(image, 0, 0, copy.getWidth(), copy.getHeight(), null);
            pen.dispose();
            try {
                for (var code : new GenericMultipleBarcodeReader(new MultiFormatReader()).decodeMultiple(
                        new BinaryBitmap(new HybridBinarizer(new BufferedImageLuminanceSource(copy))),
                        Map.of(com.google.zxing.DecodeHintType.TRY_HARDER, true))) found.add(code.getText());
            } catch (com.google.zxing.NotFoundException none) {
                // Nothing readable at this size; the assertion reports it if no size works.
            }
        }
        return List.copyOf(found);
    }

    private static List<String> names(ObjectNode design) {
        return design.path("front").path("elements").findValuesAsText("name");
    }

    @Test
    void referenceCardPrintsAtRealSizeWithAReadableQrCode() throws Exception {
        ObjectNode design = printer.open(REFERENCE, "PORTRAIT");
        BufferedImage image = pdfPage(design, data("ID_CARD", Map.of(), photo()), 0, "reference");

        assertThat(image.getWidth()).isBetween(636, 640);   // 54 mm at 300 dots per inch
        assertThat(image.getHeight()).isBetween(1009, 1013); // 85.6 mm
        assertThat(codes(image)).contains(LINK);
        assertThat(names(design)).contains("Photo", "Full name", "Profile code", "Card number", "Issued", "Valid until",
                "QR code", "Watermark", "Footer accent", "Card border", "Institution name", "Header circle");
        // Near the top left corner is the first colour of the blend; the photo covers the middle.
        assertThat(near(image.getRGB(30, 14), 0x102A56, 22)).isTrue();
        assertThat(near(image.getRGB(319, 260), 0xCC3333, 12)).isTrue();
    }

    private static boolean near(int actual, int wanted, int slack) {
        for (int shift : new int[] {16, 8, 0}) {
            if (Math.abs((actual >> shift & 255) - (wanted >> shift & 255)) > slack) return false;
        }
        return true;
    }

    @Test
    void wideCardAndEveryReadyMadeDesignPassTheirOwnChecks() throws Exception {
        for (String holder : List.of("STUDENT", "STAFF")) {
            for (var item : ReadyMadeDesigns.cards(holder)) {
                ObjectNode design = DesignRules.check(item.design().toString(), "ID_CARD");
                BufferedImage image = pdfPage(design, data("ID_CARD", DesignFields.samples("ID_CARD", holder), photo()), 0, holder + "-" + item.key());
                if (!item.key().equals("blank")) assertThat(codes(image)).as(item.key()).contains(LINK);
                if (item.key().equals("campus")) pdfPage(design, data("ID_CARD", Map.of(), null), 1, holder + "-campus-back");
            }
        }
        for (String type : List.of("BONAFIDE", "TRANSFER_CERTIFICATE", "CONDUCT", "DEGREE")) {
            for (var item : ReadyMadeDesigns.certificates(type)) {
                ObjectNode design = DesignRules.check(item.design().toString(), "CERTIFICATE");
                if (type.equals("BONAFIDE")) {
                    assertThat(codes(pdfPage(design, data("CERTIFICATE", Map.of(), null), 0, "certificate-" + item.key()))).contains(LINK);
                }
            }
        }
    }

    @Test
    void longNameMissingPhotoAndFieldsSwitchedOff() throws Exception {
        ObjectNode settings = DesignRules.read(REFERENCE);
        settings.put("showCardNumber", false).put("showQr", false).put("showWatermark", false).put("showInstitution", false);
        ObjectNode design = printer.open(settings.toString(), "PORTRAIT");
        assertThat(names(design)).doesNotContain("Card number", "QR code", "Watermark", "Institution name", "Logo")
                .contains("Profile code", "Issued", "Valid until");
        // The later details move up, so there is no hole where the card number was.
        assertThat(design.path("front").path("elements").findParents("field").get(1).path("field").asText()).isEqualTo("issueDate");

        BufferedImage image = pdfPage(design, data("ID_CARD", Map.of("fullName", LONG_NAME), null), 0, "long-name");
        // No ink of the name outside its place at the side edges of the card.
        for (int y = 520; y < 600; y++) {
            assertThat(near(image.getRGB(14, y), 0xF1F5F9, 6)).isTrue();
            assertThat(near(image.getRGB(image.getWidth() - 15, y), 0xF1F5F9, 6)).isTrue();
        }
        var style = new DesignText.Style("MODERN", "BOLD", 11, 0);
        var block = DesignText.layout(LONG_NAME, style, 47, 5.7, 1.1);
        assertThat(block.lines()).hasSizeBetween(1, 2);
        assertThat(block.lines()).allMatch(line -> line.width() <= 47.05);
    }

    @Test
    void kannadaAndHindiLettersAreJoinedNotQuestionMarks() throws Exception {
        ObjectNode design = printer.open(REFERENCE, "PORTRAIT");
        pdfPage(design, data("ID_CARD", Map.of("fullName", "ಶ್ರೀನಿವಾಸ ಕೃಷ್ಣ", "institutionName", "ज्ञान विद्यालय, Bengaluru"), null), 0, "scripts");
        var style = new DesignText.Style("MODERN", "BOLD", 20, 0);
        // The joined pair is narrower than its letters written one by one: the text engine really joined them.
        assertThat(DesignText.measure("ಕೃಷ್ಣ", style)).isLessThan(DesignText.measure("ಕೃ", style) + DesignText.measure("ಷ", style)
                + DesignText.measure("್", style) + DesignText.measure("ಣ", style) - 0.5);
    }

    @Test
    void namesAreDrawnNeverWrittenIntoThePicture() {
        String attack = "<script>alert(1)</script>\"><img src=x>";
        ObjectNode design = printer.open(REFERENCE, "PORTRAIT");
        ((ObjectNode) design.path("front").path("elements").get(0)).put("name", attack);
        var job = new DocumentPrinter.Job(design, data("ID_CARD", Map.of("fullName", attack), null));
        assertThat(printer.toSvg(job, attack)).doesNotContain("<script").doesNotContain("<img").contains("&lt;script&gt;");
        assertThat(printer.toPrintPage(job, attack)).doesNotContain("<script").contains("@page{size:54mm 85.6mm");
        assertThat(printer.preview(job).getFirst().items()).allMatch(part -> !part.svg().contains("<script"));
    }

    @Test
    void oldPlainSettingsKeepTheirPlainLook() throws Exception {
        String old = "{\"showQr\":true,\"textColor\":\"#0f172a\",\"headerColor\":\"#172554\",\"backgroundColor\":\"#ffffff\"}";
        ObjectNode design = printer.open(old, "PORTRAIT");
        assertThat(names(design)).contains("QR hint").doesNotContain("Watermark", "Footer accent", "Header circle");
        assertThat(codes(pdfPage(design, data("ID_CARD", Map.of(), null), 0, "plain"))).contains(LINK);
        pdfPage(printer.open(old, "LANDSCAPE"), data("ID_CARD", Map.of(), photo()), 0, "plain-wide");
    }

    @Test
    void settingsKeepEveryKeyAndWrongValuesAreNamed() {
        ObjectNode settings = DesignRules.read(REFERENCE);
        settings.put("schoolOwnKey", "kept");
        assertThat(DesignRules.check(settings.toString(), "ID_CARD")).isEqualTo(settings);

        refused("{\"headerColor\":\"red\"}", "ID_CARD", "headerColor");
        refused("{\"headerColor\":\"#fff\\\" onload=\\\"x\"}", "ID_CARD", "headerColor");
        refused("{\"qrStyle\":\"star\"}", "ID_CARD", "framed, plain");
        refused("{\"showQr\":\"yes\"}", "ID_CARD", "true or false");
        refused("{\"gradientColors\":[\"#112233\"]}", "ID_CARD", "2 to 5");
        refused("{\"borderRadius\":999}", "ID_CARD", "borderRadius");
        refused("{oops", "ID_CARD", "not valid JSON");
        refused(REFERENCE, "CERTIFICATE", "page with items");
    }

    @Test
    void aCertificateMustShowItsNumberAndQrCode() {
        ObjectNode page = ReadyMadeDesigns.certificates("BONAFIDE").getLast().design();
        assertThat(DesignRules.check(page.toString(), "CERTIFICATE")).isNotNull();
        var items = (com.fasterxml.jackson.databind.node.ArrayNode) page.path("front").path("elements");
        ObjectNode qr = (ObjectNode) items.get(0);
        qr.put("visible", false);
        refused(page.toString(), "CERTIFICATE", "QR code");
        qr.put("visible", true).put("x", 400);
        refused(page.toString(), "CERTIFICATE", "QR code");
        qr.put("x", 10).put("w", 8);
        refused(page.toString(), "CERTIFICATE", "at least 12 mm");
        qr.put("w", 28);
        ((ObjectNode) items.get(1)).put("text", "No number here");
        refused(page.toString(), "CERTIFICATE", "certificate number");
        ((ObjectNode) items.get(1)).put("text", "{{password}}");
        refused(page.toString(), "CERTIFICATE", "not a known detail");
    }

    @Test
    void aCancelledCertificateIsMarkedAndTheSavedDesignIsUntouched() throws Exception {
        ObjectNode design = ReadyMadeDesigns.certificates("BONAFIDE").getFirst().design();
        String before = design.toString();
        pdfPage(printer.markRevoked(design), data("CERTIFICATE", Map.of(), null), 0, "certificate-revoked");
        assertThat(names(printer.markRevoked(design))).contains("Revoked");
        assertThat(design.toString()).isEqualTo(before);
    }

    @Test
    void aDamagedPictureIsLeftOut() {
        assertThat(DesignImage.read("not a picture".getBytes(), 1400)).isNull();
        assertThat(DesignImage.read(null, 1400)).isNull();
    }

    @Test
    void aDesignMustShowTheNameInsideThePage() {
        // What went wrong on 26 Dec: a picture of one finished card, and nothing live on it.
        String empty = "{\"version\":2,\"page\":{\"width\":54,\"height\":85.6},\"front\":{\"elements\":[%s]}}";
        String name = "{\"id\":\"e1\",\"type\":\"TEXT\",\"x\":%s,\"y\":10,\"w\":40,\"h\":6,\"text\":\"%s\"%s}";
        for (String items : List.of("", name.formatted("5", "Arav Sharma", ""), name.formatted("60", "{{fullName}}", ""),
                name.formatted("5", "{{fullName}}", ",\"visible\":false"), name.formatted("5", "{{fullName}}", ",\"opacity\":0.1"))) {
            assertThatThrownBy(() -> DesignRules.mustShowName(DesignRules.read(empty.formatted(items))))
                    .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("does not show the person's name");
        }
        DesignRules.mustShowName(DesignRules.read(empty.formatted(name.formatted("5", "Name: {{ fullName }}", ""))));
        // Written upright along the left edge: its unturned box starts outside the page, but it is seen inside.
        DesignRules.mustShowName(DesignRules.read(empty.formatted(name.formatted("-12", "{{fullName}}", ",\"rotation\":90").replace("\"y\":10", "\"y\":30"))));
        DesignRules.mustShowName(DesignRules.read("{\"showQr\":false}"));
        for (String holder : List.of("STUDENT", "STAFF")) ReadyMadeDesigns.cards(holder).stream().filter(item -> !item.key().equals("blank"))
                .forEach(item -> DesignRules.mustShowName(item.design()));
        for (String type : List.of("BONAFIDE", "DEGREE")) ReadyMadeDesigns.certificates(type).stream().filter(item -> !item.key().equals("empty"))
                .forEach(item -> DesignRules.mustShowName(item.design()));
    }

    @Test
    void anUprightBarcodeOnACardGivesTheExactCardNumber() throws Exception {
        DesignBuilder card = new DesignBuilder("ID_CARD", 54, 85.6, 3).side("front", "#FFFFFF");
        card.add("BARCODE", "Barcode", 26, 38, 44, 9).set("rotation", 90);
        ObjectNode design = DesignRules.check(card.build().toString(), "ID_CARD");
        assertThat(codes(pdfPage(design, data("ID_CARD", Map.of("cardNumber", "EDU-1A2B3C4D"), null), 0, "barcode"))).containsExactly("EDU-1A2B3C4D");
    }

    @Test
    void aWaveKeepsItsShapeAndHoleAndBadShapesAreRefused() throws Exception {
        DesignBuilder card = new DesignBuilder("ID_CARD", 54, 85.6, 0).side("front", "#FFFFFF");
        card.add("SHAPE", "Wave", 0, 0, 54, 85.6).set("shape", "PATH").set("fill", "#0000FF");
        ObjectNode design = card.build();
        com.fasterxml.jackson.databind.JsonNode lines = DesignBuilder.JSON.readTree("[[0,0,1000,0,1000,500,0,500],[400,100,600,100,600,300,400,300]]");
        ((ObjectNode) design.path("front").path("elements").get(0)).set("path", lines);
        BufferedImage image = pdfPage(DesignRules.check(design.toString(), "ID_CARD"), data("ID_CARD", Map.of(), null), 0, "wave");
        assertThat(near(image.getRGB(100, 200), 0x0000FF, 3)).isTrue();
        assertThat(near(image.getRGB(319, 200), 0xFFFFFF, 3)).isTrue();
        assertThat(near(image.getRGB(319, 800), 0xFFFFFF, 3)).isTrue();
        refused(design.toString().replace("[[0,0,1000,0,1000,500,0,500]", "[[0,0,1000]"), "ID_CARD", "closed shape");
        refused(design.toString().replace("[[0,0,1000,0", "[[0,0,9000,0"), "ID_CARD", "from 0 to 1000");
    }

    @Test
    void picturesKeepEnoughDotsForTheirPrintedSize() {
        BufferedImage big = new BufferedImage(5000, 3000, BufferedImage.TYPE_INT_RGB);
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            ImageIO.write(big, "jpg", output);
            DesignImage a4 = DesignImage.read(output.toByteArray(), DesignImage.MAX_SIDE), face = DesignImage.read(output.toByteArray(), 430);
            assertThat(a4.width()).isEqualTo(3508);
            assertThat(face.width()).isEqualTo(430);
            assertThat(face.height()).isEqualTo(258);
        } catch (java.io.IOException ex) { throw new java.io.UncheckedIOException(ex); }
        assertThat(DocumentDataReader.photoDots(printer.open(REFERENCE, "PORTRAIT"))).isBetween(300, 700);
        assertThat(DocumentDataReader.photoDots(printer.open("{\"showPhoto\":false}", "PORTRAIT"))).isZero();
    }

    @Test
    void fiveHundredCardsWithDifferentPhotosStayFastAndSmall() throws Exception {
        ObjectNode design = printer.open(REFERENCE, "PORTRAIT");
        int dots = DocumentDataReader.photoDots(design);
        java.util.Random random = new java.util.Random(1);
        long start = System.nanoTime(), drawing = 0;
        List<DocumentPrinter.Job> jobs = new java.util.ArrayList<>();
        for (int i = 0; i < 500; i++) {
            long own = System.nanoTime();
            // As big as a stored profile photo, and as hard to pack as a real one.
            BufferedImage face = new BufferedImage(900, 1200, BufferedImage.TYPE_INT_RGB);
            var pen = face.createGraphics();
            for (int spot = 0; spot < 300; spot++) {
                pen.setColor(new java.awt.Color(random.nextInt(0x1000000)));
                pen.fillOval(random.nextInt(900), random.nextInt(1200), 20 + random.nextInt(200), 20 + random.nextInt(200));
            }
            pen.dispose();
            ByteArrayOutputStream stored = new ByteArrayOutputStream();
            ImageIO.write(face, "jpg", stored);
            // Drawing the pretend photos is work of this test, not of the card maker, so it is not counted.
            drawing += System.nanoTime() - own;
            jobs.add(new DocumentPrinter.Job(design, data("ID_CARD", Map.of("fullName", "Student " + i, "cardNumber", "EDU-" + i), DesignImage.read(stored.toByteArray(), dots))));
        }
        byte[] pdf = printer.toPdf(jobs);
        long took = System.nanoTime() - start - drawing;
        assertThat(java.time.Duration.ofNanos(took)).isLessThan(java.time.Duration.ofSeconds(60));
        assertThat(pdf.length).isLessThan(80 * 1024 * 1024);
        System.out.println("500 cards: " + took / 1_000_000 + " ms, " + pdf.length / 1024 + " KB");
    }

    @Test
    void fiveHundredCardsShareOneLogo() {
        DesignImage logo = photo();
        ObjectNode design = printer.open(REFERENCE, "PORTRAIT");
        DesignData base = data("ID_CARD", Map.of(), null);
        DesignData card = new DesignData(base.fields(), LINK, "EDU-1", null, logo, Map.of(), false);
        byte[] pdf = printer.toPdf(java.util.Collections.nCopies(500, new DocumentPrinter.Job(design, card)));
        assertThat(pdf.length).isLessThan(12_000_000);
    }

    private static void refused(String json, String kind, String reason) {
        assertThatThrownBy(() -> DesignRules.check(json, kind)).isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining(reason);
    }
}
