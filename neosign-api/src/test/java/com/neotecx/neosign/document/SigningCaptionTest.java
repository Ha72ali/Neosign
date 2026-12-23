package com.neotecx.neosign.document;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SigningCaptionTest {
    @Test void stampsFollowRecipientsAndRotatedPages() throws Exception {
        for(int rotation : new int[]{0,90,180,270}) {
            var original = new ByteArrayOutputStream();
            try(var doc=new PDDocument()){
                var page = new PDPage();
                page.setCropBox(new PDRectangle(18,20,570,730));
                page.setRotation(rotation);
                doc.addPage(page);
                if(rotation!=0) doc.addPage(new PDPage());
                doc.save(original);
            }
            var docs=mock(DocumentService.class);
            when(docs.downloadVerified(1L,2L,1)).thenReturn(new DocumentService.Download("test.pdf",original.toByteArray()));
            var db=mock(JdbcTemplate.class);
            var json=new ObjectMapper();
            var fields=List.of(
                new PreparationController.Field("one","a","SIGNATURE",1,0,0,.35,.14,true),
                new PreparationController.Field("repeat","a","SIGNATURE",1,.65,.86,.35,.14,true),
                new PreparationController.Field("two","b","SIGNATURE",1,0,.86,.35,.14,true),
                new PreparationController.Field("empty","b","SIGNATURE",1,.5,.4,.35,.14,false)
            );
            var draft=new PreparationController.Draft(1,List.of(),fields);
            var rows=List.<Map<String,Object>>of(
                Map.of("recipient_key","a","values_json",json.writeValueAsString(Map.of("one","Alice","repeat","Alice")),
                    "signed_us",Instant.parse("2026-12-23T19:00:45Z").toEpochMilli()*1000),
                Map.of("recipient_key","b","values_json",json.writeValueAsString(Map.of("two","Bob")),
                    "signed_us",Instant.parse("2026-12-24T11:03:06Z").toEpochMilli()*1000)
            );
            when(db.queryForList(contains("FROM signing_submissions"),eq(1L),eq(3L))).thenReturn(rows);
            var output = new AtomicReference<byte[]>();
            when(db.update(contains("INSERT INTO signing_outputs"),eq(1L),eq(3L),any(byte[].class),anyString()))
                .thenAnswer(inv -> { output.set(inv.getArgument(3)); return 1; });
            new SigningPdfService(db,json,docs).finish(1L,3L,Map.of("document_id",2,"version_number",1,
                "draft_payload",json.writeValueAsString(draft)));
            try(var signed=Loader.loadPDF(output.get())){
                var text=new PDFTextStripper();
                text.setEndPage(1);
                String first=text.getText(signed);
                assertEquals(2,first.split("Signed on: 24 Dec 2026, 12:30:45 AM IST",-1).length-1,first);
                assertTrue(first.contains("Signed on: 24 Dec 2026, 04:33:06 PM IST"),first);
                if(rotation!=0){
                    text.setStartPage(2);
                    text.setEndPage(2);
                    assertTrue(text.getText(signed).isBlank());
                }
            }
            Files.write(Path.of("target","caption-"+rotation+".pdf"),output.get());
        }
    }
}
