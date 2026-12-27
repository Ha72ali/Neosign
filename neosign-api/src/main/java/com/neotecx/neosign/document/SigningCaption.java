package com.neotecx.neosign.document;

import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

final class SigningCaption {
    static final DateTimeFormatter IST = DateTimeFormatter
        .ofPattern("dd MMM uuuu, hh:mm:ss a 'IST'", Locale.ENGLISH)
        .withZone(ZoneId.of("Asia/Kolkata"));

    private SigningCaption() {}

    static float draw(PDPageContentStream cs, Instant time, float x, float y, float width, float height)
            throws IOException {
        var font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
        String stamp = IST.format(time);
        String label = "Signed on: " + stamp;
        String[] lines = {label};
        float size = Math.min(8f, Math.min(width * 960 / font.getStringWidth(label),height / 5));
        if(size < 6 && height >= 32){
            lines = new String[]{"Signed on: " + stamp.substring(0,12),stamp.substring(13)};
            size = Math.min(8f, height / 8);
            for(String line:lines) size = Math.min(size,width * 960 / font.getStringWidth(line));
        }
        cs.saveGraphicsState();
        cs.setNonStrokingColor(new java.awt.Color(30,41,59));
        for(int i=0;i<lines.length;i++){
            float left=x+(width-font.getStringWidth(lines[i])*size/1000)/2;
            cs.beginText();
            cs.setFont(font,size);
            cs.newLineAtOffset(left,y+size*(0.35f+(lines.length-1-i)*1.18f));
            cs.showText(lines[i]);
            cs.endText();
        }
        cs.restoreGraphicsState();
        return size*(lines.length*1.18f+0.35f);
    }
}
