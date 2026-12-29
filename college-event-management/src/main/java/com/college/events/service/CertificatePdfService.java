package com.college.events.service;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import com.college.events.exception.ApiException;
import com.college.events.model.CertificateInfo;
import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Image;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.pdf.BaseFont;
import com.lowagie.text.pdf.PdfContentByte;
import com.lowagie.text.pdf.PdfWriter;

/**
 * Creates the participation certificate as a PDF file (A4 landscape).
 *
 * Layout (top to bottom): college logo, title, student name, USN + department + semester,
 * event name, date and venue, then the PRINCIPAL's signature at the bottom centre.
 * (No Event Coordinator / HOD signatures.)
 *
 * Everything is placed at exact positions (x, y in points; 0,0 is the bottom-left corner),
 * and long names / titles are shrunk automatically so they always fit.
 */
@Service
public class CertificatePdfService {

    private static final Color GOLD = new Color(184, 135, 10);
    private static final Color NAVY = new Color(31, 28, 74);
    private static final Color GRAY = new Color(89, 89, 89);
    private static final Color CREAM = new Color(255, 253, 245);

    private static final DateTimeFormatter LONG_DATE = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH);

    private final String collegeName;
    private final String collegeLocation;
    private final String principalName;

    public CertificatePdfService(@Value("${college.name:ATME College of Engineering}") String collegeName,
                                 @Value("${college.location:Mysore}") String collegeLocation,
                                 @Value("${college.principal-name:Principal}") String principalName) {
        this.collegeName = collegeName;
        this.collegeLocation = collegeLocation;
        this.principalName = principalName == null ? "" : principalName.trim();
    }

    public byte[] generate(CertificateInfo c) {
        try {
            Document document = new Document(PageSize.A4.rotate(), 0, 0, 0, 0);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            PdfWriter writer = PdfWriter.getInstance(document, out);
            document.open();
            document.add(new Paragraph(" "));   // makes sure the first page is created

            float w = document.getPageSize().getWidth();     // 842
            float h = document.getPageSize().getHeight();    // 595
            float mid = w / 2;
            PdfContentByte cb = writer.getDirectContent();

            BaseFont timesBold = BaseFont.createFont(BaseFont.TIMES_BOLD, BaseFont.WINANSI, BaseFont.NOT_EMBEDDED);
            BaseFont timesBoldItalic = BaseFont.createFont(BaseFont.TIMES_BOLDITALIC, BaseFont.WINANSI, BaseFont.NOT_EMBEDDED);
            BaseFont timesItalic = BaseFont.createFont(BaseFont.TIMES_ITALIC, BaseFont.WINANSI, BaseFont.NOT_EMBEDDED);
            BaseFont times = BaseFont.createFont(BaseFont.TIMES_ROMAN, BaseFont.WINANSI, BaseFont.NOT_EMBEDDED);
            BaseFont helvetica = BaseFont.createFont(BaseFont.HELVETICA, BaseFont.WINANSI, BaseFont.NOT_EMBEDDED);

            // ---------- background and double gold border ----------
            cb.setColorFill(CREAM);
            cb.rectangle(0, 0, w, h);
            cb.fill();
            cb.setColorStroke(GOLD);
            cb.setLineWidth(3.5f);
            cb.rectangle(20, 20, w - 40, h - 40);
            cb.stroke();
            cb.setLineWidth(0.8f);
            cb.rectangle(29, 29, w - 58, h - 58);
            cb.stroke();

            // ---------- college logo (top centre) ----------
            Image logo = loadImage("/static/images/college-logo.png");
            if (logo != null) {
                logo.scaleToFit(250, 68);
                logo.setAbsolutePosition(mid - logo.getScaledWidth() / 2, h - 48 - logo.getScaledHeight());
                cb.addImage(logo);
            }

            // ---------- title ----------
            drawCentered(cb, timesBold, 32, GOLD, "CERTIFICATE OF PARTICIPATION", mid, 440);
            cb.setColorStroke(GOLD);
            cb.setLineWidth(1.2f);
            cb.moveTo(mid - 110, 428);
            cb.lineTo(mid + 110, 428);
            cb.stroke();

            drawCentered(cb, timesItalic, 15, GRAY, "This is to certify that", mid, 396);

            // ---------- student name (shrinks if very long) + underline ----------
            String name = clean(c.studentName());
            float nameSize = fit(timesBoldItalic, name, 34, 640, 18);
            drawCentered(cb, timesBoldItalic, nameSize, NAVY, name, mid, 352);
            float nameWidth = timesBoldItalic.getWidthPoint(name, nameSize);
            cb.setColorStroke(GOLD);
            cb.setLineWidth(1f);
            cb.moveTo(mid - nameWidth / 2 - 20, 342);
            cb.lineTo(mid + nameWidth / 2 + 20, 342);
            cb.stroke();

            // ---------- USN | Department | Semester (department comes from the student's profile) ----------
            String info = "USN: " + clean(c.usn()) + "   |   Department: " + clean(c.department())
                    + (c.semester() != null ? "   |   Semester: " + c.semester() : "");
            drawCentered(cb, helvetica, fit(helvetica, info, 13, 700, 9), GRAY, info, mid, 316);

            // ---------- event ----------
            drawCentered(cb, times, 15, GRAY, "has successfully participated in", mid, 284);
            String event = clean(c.eventTitle());
            drawCentered(cb, timesBold, fit(timesBold, event, 26, 660, 14), NAVY, event, mid, 252);

            String when = "held on " + c.eventDate().format(LONG_DATE) + " at " + clean(c.venue());
            drawCentered(cb, times, fit(times, when, 15, 700, 10), GRAY, when, mid, 224);
            if (c.organizer() != null && !c.organizer().isBlank()) {
                String org = "Organized by " + clean(c.organizer());
                drawCentered(cb, times, fit(times, org, 15, 700, 10), GRAY, org, mid, 203);
            }

            // ---------- Principal's signature (bottom centre) ----------
            Image signature = loadImage("/static/images/principal-signature.png");
            if (signature != null) {
                signature.scaleToFit(150, 50);
                signature.setAbsolutePosition(mid - signature.getScaledWidth() / 2, 98);
                cb.addImage(signature);
            }
            cb.setColorStroke(GRAY);
            cb.setLineWidth(0.8f);
            cb.moveTo(mid - 95, 92);
            cb.lineTo(mid + 95, 92);
            cb.stroke();

            boolean hasName = !principalName.isEmpty() && !principalName.equalsIgnoreCase("Principal");
            if (hasName) {
                drawCentered(cb, timesBold, 14, NAVY, clean(principalName), mid, 76);
                drawCentered(cb, times, 11, GRAY, "Principal", mid, 63);
                drawCentered(cb, times, 10, GRAY, clean(collegeName) + ", " + clean(collegeLocation), mid, 50);
            } else {
                drawCentered(cb, timesBold, 14, NAVY, "Principal", mid, 76);
                drawCentered(cb, times, 10, GRAY, clean(collegeName) + ", " + clean(collegeLocation), mid, 62);
            }

            // ---------- certificate number (left) and issue date (right) ----------
            cb.beginText();
            cb.setFontAndSize(helvetica, 9);
            cb.setColorFill(GRAY);
            cb.showTextAligned(PdfContentByte.ALIGN_LEFT, "Certificate No: " + clean(c.certificateNo()), 52, 52, 0);
            cb.showTextAligned(PdfContentByte.ALIGN_RIGHT, "Issued on: " + clean(c.issuedOn()), w - 52, 52, 0);
            cb.endText();

            document.close();
            return out.toByteArray();
        } catch (DocumentException | IOException e) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "Could not create the certificate PDF");
        }
    }

    // ------------------------------------------------------------------ helpers
    private void drawCentered(PdfContentByte cb, BaseFont font, float size, Color color,
                              String text, float x, float y) {
        cb.beginText();
        cb.setFontAndSize(font, size);
        cb.setColorFill(color);
        cb.showTextAligned(PdfContentByte.ALIGN_CENTER, text, x, y, 0);
        cb.endText();
    }

    // Reduces the font size until the text fits in maxWidth
    private float fit(BaseFont font, String text, float size, float maxWidth, float minSize) {
        while (size > minSize && font.getWidthPoint(text, size) > maxWidth) {
            size -= 1;
        }
        return size;
    }

    // The standard PDF fonts only know Western characters. Anything else is replaced by "?".
    private String clean(String text) {
        if (text == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (char ch : text.toCharArray()) {
            sb.append(ch < 256 ? ch : '?');
        }
        return sb.toString().trim();
    }

    // Reads an image from src/main/resources/static/images/. Returns null if the file is missing.
    private Image loadImage(String classpathLocation) {
        try (InputStream in = getClass().getResourceAsStream(classpathLocation)) {
            if (in == null) {
                return null;
            }
            return Image.getInstance(in.readAllBytes());
        } catch (Exception e) {
            return null;
        }
    }
}
