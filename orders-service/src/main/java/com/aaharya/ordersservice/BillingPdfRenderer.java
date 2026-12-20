package com.aaharya.ordersservice;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.text.Normalizer;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.springframework.stereotype.Component;

@Component
final class BillingPdfRenderer {
    private static final float PAGE_WIDTH = PDRectangle.A4.getWidth();
    private static final float PAGE_HEIGHT = PDRectangle.A4.getHeight();
    private static final float LEFT = 40;
    private static final float RIGHT = 40;
    private static final float BODY_WIDTH = PAGE_WIDTH - LEFT - RIGHT;
    private static final Color INK = new Color(15, 23, 42);
    private static final Color MUTED = new Color(71, 85, 105);
    private static final Color RULE = new Color(226, 232, 240);
    private static final Color HEADER = new Color(241, 245, 249);
    private static final Color ALT = new Color(248, 250, 252);
    private static final PDType1Font NORMAL = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
    private static final PDType1Font BOLD = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH);

    byte[] render(Map<String, Object> model) {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            Layout layout = new Layout(document);
            boolean invoice = model.containsKey("invoiceNumber");
            if (invoice) invoice(layout, model); else creditNote(layout, model);
            layout.close();
            document.getDocumentInformation().setTitle("Vastramira Billing Document");
            document.save(output);
            return output.toByteArray();
        } catch (IOException error) {
            throw new IllegalStateException("Could not render billing PDF", error);
        }
    }

    private void invoice(Layout page, Map<String, Object> data) throws IOException {
        float top = businessHeader(page, data, "TAX INVOICE");
        String billTo = joined(data.get("customerName"), data.get("customerPhone"), data.get("billingAddress"));
        text(page, "BILL TO", BOLD, 9, MUTED, LEFT, top);
        float leftTop = wrapped(page, valueOr(billTo, "—"), NORMAL, 9, INK, LEFT, top + 13, 240, 12) + 8;
        if (present(data.get("shippingAddress"))) {
            text(page, "SHIP TO", BOLD, 9, MUTED, LEFT, leftTop);
            leftTop = wrapped(page, string(data.get("shippingAddress")), NORMAL, 9, INK, LEFT, leftTop + 13, 240, 12) + 8;
        }
        List<String[]> meta = new ArrayList<>();
        meta.add(new String[]{"Invoice No", valueOr(data.get("invoiceNumber"), "—")});
        meta.add(new String[]{"Invoice Date", date(data.get("invoiceDate"))});
        meta.add(new String[]{"Order Ref", "#" + tail(data.get("order"), 8).toUpperCase(Locale.ROOT)});
        meta.add(new String[]{"Payment", valueOr(data.get("paymentMethod"), "—") + (Boolean.TRUE.equals(data.get("isPaid")) ? " (Paid)" : " (Unpaid)")});
        if (present(data.get("paymentId"))) meta.add(new String[]{"Payment Ref", string(data.get("paymentId"))});
        float rightTop = keyValues(page, meta, 320, top, 90, 155);
        page.top = Math.max(leftTop, rightTop) + 8;

        List<List<String>> rows = new ArrayList<>();
        for (Map<String, Object> item : maps(data.get("items"))) {
            String description = joined(item.get("name"), present(item.get("sku")) ? "SKU: " + item.get("sku") : null,
                joined(item.get("size"), item.get("color"), " / "));
            rows.add(List.of(description, string(item.get("quantity")), money(item.get("unitPrice")), money(item.get("discount")),
                money(item.get("taxableAmount")), money(item.get("taxAmount")), money(item.get("lineTotal"))));
        }
        drawTable(page, new String[]{"Product", "Qty", "Unit", "Discount", "Taxable", "GST", "Total"},
            new float[]{170, 35, 55, 55, 55, 50, 55}, rows);

        List<String[]> totals = new ArrayList<>();
        totals.add(new String[]{"Subtotal", money(data.get("subtotal"))});
        totals.add(new String[]{"Discount" + (present(data.get("couponCode")) ? " (" + data.get("couponCode") + ")" : ""), "-" + money(data.get("discountAmount"))});
        if (number(data.get("igst")) > 0) totals.add(new String[]{"IGST", money(data.get("igst"))});
        else if (number(data.get("cgst")) > 0 || number(data.get("sgst")) > 0) {
            totals.add(new String[]{"CGST", money(data.get("cgst"))});
            totals.add(new String[]{"SGST", money(data.get("sgst"))});
        } else totals.add(new String[]{"GST", money(data.get("tax"))});
        totals.add(new String[]{"Shipping", money(data.get("deliveryFee"))});
        totals.add(new String[]{"Grand Total", money(data.get("grandTotal"))});
        drawTotals(page, totals, false);
        page.top += 10;
        wrapped(page, "This invoice is a permanent record of the original order and is not altered after issue.", NORMAL, 8, MUTED, LEFT, page.top, BODY_WIDTH, 11);
    }

    private void creditNote(Layout page, Map<String, Object> data) throws IOException {
        float top = businessHeader(page, data, "CREDIT NOTE");
        String customer = joined(data.get("customerName"), data.get("customerPhone"), data.get("billingAddress"));
        text(page, "CUSTOMER", BOLD, 9, MUTED, LEFT, top);
        float leftTop = wrapped(page, valueOr(customer, "—"), NORMAL, 9, INK, LEFT, top + 13, 240, 12) + 8;
        List<String[]> meta = new ArrayList<>();
        meta.add(new String[]{"Credit Note", valueOr(data.get("creditNoteNumber"), "—")});
        meta.add(new String[]{"Date", date(data.get("creditNoteDate"))});
        meta.add(new String[]{"Original Invoice", valueOr(data.get("originalInvoiceNumber"), "—")});
        meta.add(new String[]{"Invoice Date", date(data.get("originalInvoiceDate"))});
        meta.add(new String[]{"Order", tail(data.get("order"), 8).toUpperCase(Locale.ROOT)});
        if (present(data.get("reason"))) meta.add(new String[]{"Reason", string(data.get("reason"))});
        page.top = Math.max(leftTop, keyValues(page, meta, 320, top, 90, 155)) + 8;

        List<List<String>> rows = new ArrayList<>();
        for (Map<String, Object> item : maps(data.get("items"))) {
            String description = joined(item.get("name"), present(item.get("sku")) ? "SKU: " + item.get("sku") : null);
            rows.add(List.of(description, string(item.get("quantity")), money(item.get("unitPrice")), money(item.get("discountShare")),
                money(item.get("taxableAmount")), money(item.get("taxShare")), money(item.get("refundAmount"))));
        }
        drawTable(page, new String[]{"Returned Product", "Qty", "Unit", "Discount", "Taxable", "GST", "Credit"},
            new float[]{170, 35, 55, 55, 55, 50, 55}, rows);
        drawTotals(page, List.of(
            new String[]{"Discount allocated", money(data.get("discountAmount"))},
            new String[]{"Taxable value", money(data.get("taxableAmount"))},
            new String[]{"GST / Tax", money(data.get("tax"))},
            new String[]{"Shipping credit", money(data.get("shippingRefund"))},
            new String[]{"Credit / Refund Amount", money(data.get("creditAmount"))}), true);
    }

    private float businessHeader(Layout page, Map<String, Object> data, String title) throws IOException {
        text(page, valueOr(data.get("businessName"), "Vastramira"), BOLD, 16, INK, LEFT, 40);
        rightText(page, title, BOLD, 14, INK, 400, 155, 40);
        float top = 62;
        if (present(data.get("businessAddress"))) top = wrapped(page, string(data.get("businessAddress")), NORMAL, 9, MUTED, LEFT, top, 280, 12) + 4;
        if (present(data.get("gstin"))) {
            text(page, "GSTIN: " + data.get("gstin"), BOLD, 9, MUTED, LEFT, top);
            top += 14;
        }
        line(page, LEFT, top + 4, PAGE_WIDTH - RIGHT, top + 4, RULE, 1);
        return top + 20;
    }

    private float keyValues(Layout page, List<String[]> rows, float x, float top, float labelWidth, float valueWidth) throws IOException {
        for (String[] row : rows) {
            text(page, row[0] + ":", BOLD, 9, MUTED, x, top);
            top = Math.max(top + 14, wrapped(page, row[1], NORMAL, 9, INK, x + labelWidth, top, valueWidth, 12) + 2);
        }
        return top;
    }

    private void drawTable(Layout page, String[] headers, float[] widths, List<List<String>> rows) throws IOException {
        tableHeader(page, headers, widths);
        int index = 0;
        for (List<String> row : rows) {
            List<String> productLines = wrap(string(row.getFirst()), NORMAL, 8, widths[0] - 8);
            float height = Math.max(20, productLines.size() * 10 + 8);
            if (page.top + height > PAGE_HEIGHT - 48) tableHeader(page, headers, widths);
            if ((index++ % 2) == 1) rect(page, LEFT, page.top, sum(widths), height, ALT);
            float textTop = page.top + 4;
            drawLines(page, productLines, NORMAL, 8, INK, LEFT + 4, textTop, 10);
            float x = LEFT + widths[0];
            for (int i = 1; i < row.size(); i++) {
                rightText(page, row.get(i), NORMAL, 8, INK, x + 2, widths[i] - 6, textTop);
                x += widths[i];
            }
            page.top += height;
        }
        page.top += 8;
    }

    private void tableHeader(Layout page, String[] headers, float[] widths) throws IOException {
        if (page.top + 24 > PAGE_HEIGHT - 48) page.newPage();
        rect(page, LEFT, page.top, sum(widths), 22, HEADER);
        float x = LEFT + 4;
        for (int i = 0; i < headers.length; i++) {
            if (i == 0) text(page, headers[i], BOLD, 8, MUTED, x, page.top + 6);
            else rightText(page, headers[i], BOLD, 8, MUTED, x, widths[i] - 6, page.top + 6);
            x += widths[i];
        }
        page.top += 22;
    }

    private void drawTotals(Layout page, List<String[]> rows, boolean credit) throws IOException {
        if (page.top + rows.size() * 15 + 22 > PAGE_HEIGHT - 48) page.newPage();
        float labelX = credit ? 340 : 360;
        for (String[] row : rows) {
            boolean grand = (credit ? "Credit / Refund Amount" : "Grand Total").equals(row[0]);
            PDType1Font font = grand ? BOLD : NORMAL;
            float size = grand ? 11 : 9;
            text(page, row[0], font, size, INK, labelX, page.top);
            rightText(page, row[1], font, size, INK, 455, 100, page.top);
            page.top += grand ? 16 : 13;
        }
    }

    private float wrapped(Layout page, String value, PDType1Font font, float size, Color color,
                         float x, float top, float width, float leading) throws IOException {
        List<String> lines = wrap(value, font, size, width);
        drawLines(page, lines, font, size, color, x, top, leading);
        return top + lines.size() * leading;
    }

    private void drawLines(Layout page, List<String> lines, PDType1Font font, float size, Color color,
                           float x, float top, float leading) throws IOException {
        for (String line : lines) {
            text(page, line, font, size, color, x, top);
            top += leading;
        }
    }

    private List<String> wrap(String value, PDType1Font font, float size, float width) throws IOException {
        var result = new ArrayList<String>();
        for (String paragraph : printable(value).split("\\n", -1)) {
            String line = "";
            for (String word : paragraph.split("\\s+")) {
                if (word.isEmpty()) continue;
                String candidate = line.isEmpty() ? word : line + " " + word;
                if (!line.isEmpty() && textWidth(font, size, candidate) > width) {
                    result.add(line);
                    line = word;
                } else line = candidate;
            }
            result.add(line);
        }
        if (result.isEmpty()) result.add("");
        return result;
    }

    private void text(Layout page, String value, PDType1Font font, float size, Color color, float x, float top) throws IOException {
        page.stream.beginText();
        page.stream.setFont(font, size);
        page.stream.setNonStrokingColor(color);
        page.stream.newLineAtOffset(x, PAGE_HEIGHT - top - size);
        page.stream.showText(printable(value));
        page.stream.endText();
    }

    private void rightText(Layout page, String value, PDType1Font font, float size, Color color,
                           float x, float width, float top) throws IOException {
        float textWidth = Math.min(width, textWidth(font, size, printable(value)));
        text(page, value, font, size, color, x + width - textWidth, top);
    }

    private float textWidth(PDType1Font font, float size, String value) throws IOException {
        return font.getStringWidth(printable(value)) / 1000f * size;
    }

    private void rect(Layout page, float x, float top, float width, float height, Color color) throws IOException {
        page.stream.setNonStrokingColor(color);
        page.stream.addRect(x, PAGE_HEIGHT - top - height, width, height);
        page.stream.fill();
    }

    private void line(Layout page, float x1, float top1, float x2, float top2, Color color, float width) throws IOException {
        page.stream.setStrokingColor(color);
        page.stream.setLineWidth(width);
        page.stream.moveTo(x1, PAGE_HEIGHT - top1);
        page.stream.lineTo(x2, PAGE_HEIGHT - top2);
        page.stream.stroke();
    }

    private String printable(String value) {
        String normalized = Normalizer.normalize(Objects.toString(value, ""), Normalizer.Form.NFKD);
        StringBuilder result = new StringBuilder();
        normalized.codePoints().filter(c -> (c >= 32 && c <= 126) || c == '\n').forEach(result::appendCodePoint);
        return result.toString();
    }

    private String date(Object value) {
        if (!present(value)) return "—";
        String raw = string(value);
        try { return Instant.parse(raw).atZone(ZoneId.of("Asia/Kolkata")).toLocalDate().format(DATE); }
        catch (DateTimeParseException ignored) { }
        try { return OffsetDateTime.parse(raw).atZoneSameInstant(ZoneId.of("Asia/Kolkata")).toLocalDate().format(DATE); }
        catch (DateTimeParseException ignored) { }
        try { return LocalDate.parse(raw).format(DATE); }
        catch (DateTimeParseException ignored) { return "—"; }
    }

    private String money(Object value) { return String.format(Locale.ROOT, "Rs. %.2f", number(value)); }
    private double number(Object value) { try { return value instanceof Number n ? n.doubleValue() : Double.parseDouble(Objects.toString(value, "0")); } catch (Exception ignored) { return 0; } }
    private boolean present(Object value) { return value != null && !value.toString().isBlank(); }
    private String string(Object value) { return value == null ? "" : value.toString(); }
    private String valueOr(Object value, String fallback) { return present(value) ? string(value) : fallback; }
    private String tail(Object value, int length) { String s = string(value); return s.substring(Math.max(0, s.length() - length)); }
    private String joined(Object... values) {
        List<String> parts = new ArrayList<>();
        for (Object value : values) if (present(value)) parts.add(string(value));
        return String.join("\n", parts);
    }
    private float sum(float[] values) { float sum = 0; for (float value : values) sum += value; return sum; }
    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> maps(Object value) {
        if (!(value instanceof List<?> list)) return List.of();
        return list.stream().filter(Map.class::isInstance).map(item -> (Map<String, Object>) item).toList();
    }

    private static final class Layout implements AutoCloseable {
        private final PDDocument document;
        private PDPageContentStream stream;
        private float top = 40;

        private Layout(PDDocument document) throws IOException { this.document = document; newPage(); }
        private void newPage() throws IOException {
            if (stream != null) stream.close();
            PDPage page = new PDPage(PDRectangle.A4);
            document.addPage(page);
            stream = new PDPageContentStream(document, page);
            top = 40;
        }
        @Override public void close() throws IOException { if (stream != null) stream.close(); }
    }
}
