package com.edu360.api.document.design;

import java.util.List;

import com.fasterxml.jackson.databind.node.ObjectNode;

/** Finished designs a school or college can use as they are, or copy and change. Real words, no private details. */
final class ReadyMadeDesigns {
    record ReadyMade(String key, String name, String description, ObjectNode design) { }

    /** The approved reference design, with every setting it has. */
    static final String REFERENCE_SETTINGS = """
            {"layout":"portrait","shadow":"elevated","showQr":true,"qrStyle":"framed","textColor":"#13233D","cardBorder":true,
             "showExpiry":true,"typography":"modern","accentColor":"#F4B942","borderColor":"#DCE5F0","designStyle":"premium",
             "headerColor":"#102A56","headerStyle":"gradient","borderRadius":20,"detailLayout":"structured","showIssueDate":true,
             "showWatermark":true,"gradientColors":["#102A56","#2563EB","#38BDF8"],"printOptimized":true,"showCardNumber":true,
             "backgroundColor":"#F1F5F9","showInstitution":true,"showProfileCode":true,"showFooterAccent":true,
             "decorativePattern":"geometric","profileImageStyle":"rounded-square","institutionLogoStyle":"outlined"}
            """;

    private ReadyMadeDesigns() { }

    static List<ReadyMade> cards(String holderType) {
        boolean staff = "STAFF".equals(holderType);
        return List.of(
                new ReadyMade("premium", "Premium blue", "Curved blue header, large photo and a framed QR code.", settings("PORTRAIT")),
                new ReadyMade("premium-wide", "Premium blue, wide", "The same look on a wide card.", settings("LANDSCAPE")),
                new ReadyMade("campus", "Campus green, two sides", "Clean front, with rules and a signature on the back.", campus(staff)),
                new ReadyMade("bold", "Bold strip", "Strong colour strip with a round photo and a barcode.", bold(staff)),
                new ReadyMade("blank", "Empty card", "Start with a blank card and add your own items.",
                        new DesignBuilder("ID_CARD", 54, 85.6, 3).build()));
    }

    static List<ReadyMade> certificates(String type) {
        return List.of(
                new ReadyMade("classic", "Classic frame", "Double frame, elegant title and two signatures.", classic(type)),
                new ReadyMade("modern", "Modern corner", "Fresh colour bands and simple lettering.", modern(type)),
                new ReadyMade("letter", "Letter style", "An upright A4 letter with a heading, for office use.", letter(type)),
                new ReadyMade("empty", "Empty page", "Only the number and the QR code, which every certificate needs.", empty()));
    }

    private static ObjectNode settings(String layout) {
        return CardSettingsDesign.toDesign(DesignRules.read(REFERENCE_SETTINGS), layout);
    }

    private static void line(DesignBuilder page, String name, double x, double y, double w, String colour) {
        page.add("SHAPE", name, x, y, w, 0.6).set("shape", "LINE").set("borderColor", colour).set("borderWidth", 0.25);
    }

    private static ObjectNode campus(boolean staff) {
        String green = "#14532D", ink = "#1C2B22", soft = "#4B6354";
        DesignBuilder card = new DesignBuilder("ID_CARD", 54, 85.6, 3).side("front", "#FFFFFF");
        card.add("SHAPE", "Top band", 0, 0, 54, 17).set("shape", "RECT").set("fill", green);
        card.add("LOGO", "Logo", 4, 3.6, 8.5, 9.6).set("logoStyle", "filled").set("color", "#FFFFFF");
        card.add("TEXT", "Institution name", 14.5, 3.4, 36, 10).text("{{institutionName}}", "CLEAN", "BOLD", 9, "#FFFFFF", "left", "middle");
        card.add("PHOTO", "Photo", 16, 21, 22, 26).set("radius", 2).set("borderColor", green).set("borderWidth", 0.6).set("fit", "cover");
        card.add("TEXT", "Full name", 3, 48.6, 48, 6.4).text("{{fullName}}", "CLEAN", "BOLD", 12, ink, "center", "middle");
        card.add("TEXT", staff ? "Designation" : "Class", 3, 54.8, 48, 4)
                .text(staff ? "{{designation}}" : "{{classSection}}", "CLEAN", "MEDIUM", 8, soft, "center", "middle");
        String[][] rows = staff
                ? new String[][] {{"profileCode", "STAFF CODE"}, {"department", "DEPARTMENT"}, {"expiryDate", "VALID UNTIL"}}
                : new String[][] {{"profileCode", "STUDENT CODE"}, {"rollNumber", "ROLL NUMBER"}, {"expiryDate", "VALID UNTIL"}};
        for (int i = 0; i < rows.length; i++) {
            card.add("DETAIL", rows[i][1].charAt(0) + rows[i][1].substring(1).toLowerCase(java.util.Locale.ROOT), 5, 61.5 + i * 7, 26, 6.4)
                    .detail(rows[i][0], rows[i][1], "CLEAN", 7.5, ink, 4.2, soft);
        }
        card.add("QR", "QR code", 33, 61.5, 17, 17).set("padding", 0.6);
        card.add("SHAPE", "Bottom band", 0, 83, 54, 2.6).set("shape", "RECT").set("fill", green);
        card.side("back", "#F4F8F5");
        card.add("TEXT", "Back title", 4, 6, 46, 5).text("If you find this card", "CLEAN", "BOLD", 9, green, "left", "middle");
        card.add("TEXT", "Return address", 4, 12, 46, 16).text("Please return it to:\n{{institutionName}}\n{{institutionAddress}}", "CLEAN", "NORMAL", 7, ink, "left", "top");
        line(card, "Divider", 4, 31, 46, soft);
        card.add("TEXT", "Rules", 4, 34, 46, 26).text("Carry this card every day.\nDo not lend it to anyone.\nReport a lost card to the office.", "CLEAN", "NORMAL", 7, ink, "left", "top").set("lineHeight", 1.5);
        card.add("IMAGE", "Signature", 14, 62, 26, 9).set("fit", "contain");
        line(card, "Signature line", 12, 71.6, 30, soft);
        card.add("TEXT", "Signature name", 4, 72.6, 46, 4).text(staff ? "Authorised signature" : "Principal", "CLEAN", "MEDIUM", 7, ink, "center", "middle");
        return card.build();
    }

    private static ObjectNode bold(boolean staff) {
        String plum = "#4A1D5C", pink = "#E5486D", ink = "#2A1433";
        DesignBuilder card = new DesignBuilder("ID_CARD", 85.6, 54, 3).side("front", "#FFFFFF");
        card.add("SHAPE", "Side strip", 0, 0, 29, 54).set("shape", "RECT").set("fill", plum).gradient(List.of(plum, pink), 160);
        card.add("PHOTO", "Photo", 4.5, 9, 20, 20).set("shape", "ELLIPSE").set("borderColor", "#FFFFFF").set("borderWidth", 0.7).set("fit", "cover");
        card.add("TEXT", "Profile code", 2, 31, 25, 5).text("{{profileCode}}", "MODERN", "BOLD", 7.5, "#FFFFFF", "center", "middle");
        card.add("TEXT", "Valid until", 2, 45, 25, 5).text("Valid until {{expiryDate}}", "MODERN", "MEDIUM", 5.5, "#FFFFFF", "center", "middle");
        card.add("LOGO", "Logo", 32.5, 4.5, 8, 9).set("logoStyle", "outlined").set("color", plum);
        card.add("TEXT", "Institution name", 42, 4.5, 40, 9).text("{{institutionName}}", "MODERN", "BOLD", 8.5, plum, "left", "middle");
        card.add("TEXT", "Full name", 32.5, 16.5, 49.5, 8).text("{{fullName}}", "MODERN", "BOLD", 14, ink, "left", "middle");
        card.add("TEXT", staff ? "Designation" : "Class", 32.5, 24.5, 32, 5)
                .text(staff ? "{{designation}}" : "{{classSection}}", "MODERN", "MEDIUM", 8.5, pink, "left", "middle");
        card.add("QR", "QR code", 66, 25.5, 16, 16).set("padding", 0.4);
        card.add("BARCODE", "Barcode", 31.5, 42.5, 51, 9.5);
        return card.build();
    }

    private static String title(String type) {
        return switch (type == null ? "" : type) {
            case "TRANSFER_CERTIFICATE" -> "Transfer Certificate";
            case "CONDUCT" -> "Conduct Certificate";
            case "DEGREE" -> "Degree Certificate";
            default -> "Bonafide Certificate";
        };
    }

    private static String wording(String type) {
        return switch (type == null ? "" : type) {
            case "TRANSFER_CERTIFICATE" -> "studied in {{academicGroup}} at {{institutionName}}, with student code {{profileCode}}. "
                    + "All dues have been checked, and this certificate is given so that the student can join another institution.";
            case "CONDUCT" -> "is a student of {{academicGroup}} at {{institutionName}}, with student code {{profileCode}}. "
                    + "To the best of our knowledge, the student's conduct has been good.";
            case "DEGREE" -> "has completed {{academicGroup}} at {{institutionName}}, with student code {{profileCode}}, "
                    + "and has met the requirements for this award.";
            default -> "is a genuine student of {{academicGroup}} at {{institutionName}}, with student code {{profileCode}}. "
                    + "This certificate is given at the student's request.";
        };
    }

    private static void signatures(DesignBuilder page, double left, double right, double y, double width, String font, String ink) {
        page.add("IMAGE", "Signature 1", left, y - 15, width, 14).set("fit", "contain");
        line(page, "Signature line 1", left, y, width, ink);
        page.add("TEXT", "Signature name 1", left, y + 1.5, width, 6).text("Class Teacher", font, "MEDIUM", 11, ink, "center", "middle");
        page.add("IMAGE", "Signature 2", right, y - 15, width, 14).set("fit", "contain");
        line(page, "Signature line 2", right, y, width, ink);
        page.add("TEXT", "Signature name 2", right, y + 1.5, width, 6).text("Principal", font, "MEDIUM", 11, ink, "center", "middle");
    }

    private static ObjectNode classic(String type) {
        String navy = "#172554", gold = "#A8792B", ink = "#1E293B";
        DesignBuilder page = new DesignBuilder("CERTIFICATE", 297, 210, 0).side("front", "#FFFDF7");
        page.add("SHAPE", "Outer frame", 9, 9, 279, 192).set("shape", "RECT").set("borderColor", navy).set("borderWidth", 1.6).set("doubleBorder", true);
        page.add("SHAPE", "Inner frame", 15, 15, 267, 180).set("shape", "RECT").set("borderColor", gold).set("borderWidth", 0.4);
        page.add("LOGO", "Logo", 138.5, 21, 20, 22).set("logoStyle", "outlined").set("color", navy);
        page.add("TEXT", "Institution name", 30, 45, 237, 11).text("{{institutionName}}", "ELEGANT", "BOLD", 22, navy, "center", "middle");
        page.add("TEXT", "Title", 30, 60, 237, 17).text(title(type), "ELEGANT", "MEDIUM", 38, gold, "center", "middle");
        page.add("TEXT", "Opening words", 30, 82, 237, 8).text("This is to certify that", "CLASSIC", "NORMAL", 14, ink, "center", "middle");
        page.add("TEXT", "Student name", 30, 91, 237, 18).text("{{fullName}}", "SCRIPT", "NORMAL", 42, navy, "center", "middle");
        line(page, "Name line", 78, 111, 141, gold);
        page.add("TEXT", "Wording", 48, 116, 201, 26).text(wording(type), "CLASSIC", "NORMAL", 14, ink, "center", "top").set("lineHeight", 1.45);
        signatures(page, 34, 203, 171, 60, "CLASSIC", ink);
        page.add("QR", "QR code", 135.5, 147, 26, 26).set("padding", 0.8);
        page.add("TEXT", "Certificate number", 88, 175, 121, 6).text("No. {{certificateNumber}}", "CLASSIC", "MEDIUM", 10, ink, "center", "middle");
        page.add("TEXT", "Issue date", 88, 181, 121, 6).text("Issued on {{issueDate}}. Scan the code to check it.", "CLASSIC", "NORMAL", 9.5, ink, "center", "middle");
        return page.build();
    }

    private static ObjectNode modern(String type) {
        String teal = "#0F766E", sun = "#F59E0B", ink = "#0F2F2C", soft = "#46635F";
        DesignBuilder page = new DesignBuilder("CERTIFICATE", 297, 210, 0).side("front", "#FFFFFF");
        page.add("SHAPE", "Side band", 0, 0, 16, 210).set("shape", "RECT").set("fill", teal).gradient(List.of(teal, "#14B8A6"), 180);
        page.add("SHAPE", "Accent band", 16, 0, 3, 210).set("shape", "RECT").set("fill", sun);
        page.add("SHAPE", "Corner circle", 247, -45, 90, 90).set("shape", "ELLIPSE").set("fill", "#CCFBF1").set("opacity", 0.7);
        page.add("LOGO", "Logo", 36, 20, 18, 20).set("logoStyle", "filled").set("color", teal);
        page.add("TEXT", "Institution name", 59, 20, 175, 20).text("{{institutionName}}", "MODERN", "BOLD", 20, ink, "left", "middle");
        page.add("TEXT", "Title", 36, 54, 230, 19).text(title(type), "MODERN", "BOLD", 40, teal, "left", "middle");
        page.add("TEXT", "Opening words", 36, 80, 230, 8).text("This is to certify that", "CLEAN", "NORMAL", 14, soft, "left", "middle");
        page.add("TEXT", "Student name", 36, 89, 230, 15).text("{{fullName}}", "MODERN", "BOLD", 30, ink, "left", "middle");
        page.add("TEXT", "Wording", 36, 108, 205, 28).text(wording(type), "CLEAN", "NORMAL", 14, ink, "left", "top").set("lineHeight", 1.45);
        signatures(page, 36, 112, 176, 58, "CLEAN", ink);
        page.add("QR", "QR code", 239, 142, 30, 30).set("padding", 0.8);
        page.add("TEXT", "Certificate number", 189, 175, 80, 6).text("No. {{certificateNumber}}", "CLEAN", "MEDIUM", 10, ink, "right", "middle");
        page.add("TEXT", "Issue date", 189, 181, 80, 6).text("Issued on {{issueDate}}", "CLEAN", "NORMAL", 10, soft, "right", "middle");
        return page.build();
    }

    private static ObjectNode letter(String type) {
        String navy = "#1E3A5F", ink = "#1E293B", soft = "#475569";
        DesignBuilder page = new DesignBuilder("CERTIFICATE", 210, 297, 0).side("front", "#FFFFFF");
        page.add("LOGO", "Logo", 20, 18, 20, 22).set("logoStyle", "filled").set("color", navy);
        page.add("TEXT", "Institution name", 46, 18, 144, 12).text("{{institutionName}}", "CLASSIC", "BOLD", 20, navy, "left", "middle");
        page.add("TEXT", "Institution address", 46, 30, 144, 10).text("{{institutionAddress}}", "CLASSIC", "NORMAL", 10, soft, "left", "top");
        page.add("SHAPE", "Heading line", 20, 45, 170, 1).set("shape", "RECT").set("fill", navy);
        page.add("TEXT", "Certificate number", 20, 52, 100, 6).text("No. {{certificateNumber}}", "CLASSIC", "MEDIUM", 10.5, ink, "left", "middle");
        page.add("TEXT", "Issue date", 120, 52, 70, 6).text("Date: {{issueDate}}", "CLASSIC", "MEDIUM", 10.5, ink, "right", "middle");
        page.add("TEXT", "Title", 20, 76, 170, 14).text(title(type), "CLASSIC", "BOLD", 24, navy, "center", "middle");
        page.add("TEXT", "Wording", 20, 102, 170, 70).text("This is to certify that {{fullName}} " + wording(type), "CLASSIC", "NORMAL", 13, ink, "left", "top").set("lineHeight", 1.7);
        page.add("IMAGE", "Seal", 22, 196, 34, 34).set("fit", "contain");
        page.add("IMAGE", "Signature", 128, 206, 60, 16).set("fit", "contain");
        line(page, "Signature line", 128, 224, 60, ink);
        page.add("TEXT", "Signature name", 128, 226, 60, 6).text("Principal", "CLASSIC", "MEDIUM", 11, ink, "center", "middle");
        page.add("QR", "QR code", 20, 250, 28, 28).set("padding", 0.8);
        page.add("TEXT", "How to check", 53, 256, 130, 16).text("Scan this code to check that the certificate is real.", "CLASSIC", "NORMAL", 10, soft, "left", "middle");
        return page.build();
    }

    private static ObjectNode empty() {
        DesignBuilder page = new DesignBuilder("CERTIFICATE", 297, 210, 0).side("front", "#FFFFFF");
        page.add("QR", "QR code", 253, 164, 28, 28).set("padding", 0.8);
        page.add("TEXT", "Certificate number", 181, 193, 100, 6).text("No. {{certificateNumber}}", "CLEAN", "MEDIUM", 10, "#0F172A", "right", "middle");
        return page.build();
    }
}
