package com.neotecx.neosign.document;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.util.Matrix;
import java.util.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
@Service
public class SigningPdfService {
 private final JdbcTemplate db; private final ObjectMapper json; private final DocumentService docs;
 public SigningPdfService(JdbcTemplate db,ObjectMapper json,DocumentService docs){this.db=db;this.json=json;this.docs=docs;}
 private void check(boolean b,String m){if(!b)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,m);}
 PreparationController.Draft draft(Map<String,Object> r){try{return json.readValue(r.get("draft_payload").toString(),PreparationController.Draft.class);}catch(Exception e){throw new IllegalStateException(e);}}
 byte[] original(Long t,Map<String,Object> r){return docs.downloadVerified(t,((Number)r.get("document_id")).longValue(),((Number)r.get("version_number")).intValue()).bytes();}
 java.time.Instant save(Long t,Long id,Map<String,Object> r,Map<String,Object> p,Map<String,String> values){var fields=draft(r).fields().stream().filter(f->f.recipientId().equals(p.get("recipient_key"))).toList();check(values.keySet().stream().allMatch(k->fields.stream().anyMatch(f->f.id().equals(k))),"Unassigned field");for(var f:fields){String v=values.getOrDefault(f.id(),"");check(v!=null,"Invalid value");
 if(v.startsWith("data:")){
     check(Set.of("SIGNATURE","INITIALS").contains(f.type()),"Invalid image field");
     SignaturePhoto.read(v);
     continue;
 }
 check(v.length()<=10000,"Invalid value");check(!f.required()||!v.isBlank()&&(!f.type().equals("CHECKBOX")||v.equals("true")),"Required field missing");if(v.isBlank())continue;if(f.type().equals("CHECKBOX"))check(Set.of("true","false").contains(v),"Invalid checkbox");else if(v.startsWith("draw:")){check(Set.of("SIGNATURE","INITIALS").contains(f.type()),"Invalid drawing field");drawing(v);}else check(v.length()<=500&&!v.chars().anyMatch(Character::isISOControl),"Invalid text");}try{db.update("INSERT INTO signing_submissions(tenant_id,request_id,participant_id,values_json,consent_text) VALUES(?,?,?,?,?)",t,id,p.get("id"),json.writeValueAsString(values),"I consent to electronic signing and adopt my submitted signature and fields.");
    var micros=db.queryForObject("SELECT CAST(UNIX_TIMESTAMP(submitted_at)*1000000 AS SIGNED) FROM signing_submissions WHERE tenant_id=? AND request_id=? AND participant_id=?",Long.class,t,id,p.get("id"));
    return fromMicros(micros);
 }catch(com.fasterxml.jackson.core.JsonProcessingException e){throw new IllegalStateException(e);}}
 private static java.time.Instant fromMicros(long micros){
     return java.time.Instant.ofEpochSecond(micros/1000000, (micros%1000000)*1000);
 }
 private double[][] drawing(String v){try{String[] points=v.substring(5).split(";");check(points.length>=2&&points.length<=1500,"Invalid drawing");double[][] a=new double[points.length][2];for(int i=0;i<points.length;i++){if(points[i].equals("|")){check(i>0&&i<points.length-1&&!points[i-1].equals("|"),"Invalid stroke break");a[i]=null;continue;}String[] xy=points[i].split(",");check(xy.length==2,"Invalid drawing");for(int j=0;j<2;j++){a[i][j]=Double.parseDouble(xy[j]);check(Double.isFinite(a[i][j])&&a[i][j]>=0&&a[i][j]<=1,"Invalid drawing");}}boolean segment=false;for(int i=1;i<a.length;i++)if(a[i]!=null&&a[i-1]!=null)segment=true;check(segment,"Drawing requires a stroke");return a;}catch(NumberFormatException e){throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid drawing");}}
 private BufferedImage image(String v){BufferedImage im=new BufferedImage(800,v.startsWith("draw:") ? 267 : 200,BufferedImage.TYPE_INT_ARGB);Graphics2D g=im.createGraphics();try{g.setColor(Color.BLACK);g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);if(v.startsWith("draw:")){var a=drawing(v);g.setStroke(new BasicStroke(5,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));for(int i=1;i<a.length;i++)if(a[i]!=null&&a[i-1]!=null)g.drawLine((int)(a[i-1][0]*790)+5,(int)(a[i-1][1]*257)+5,(int)(a[i][0]*790)+5,(int)(a[i][1]*257)+5);}else{g.setFont(new Font("SansSerif",Font.PLAIN,100));int w=g.getFontMetrics().stringWidth(v);if(w>780)g.setFont(g.getFont().deriveFont(100f*780/w));g.drawString(v,8,140);}}finally{g.dispose();}return im;}
 void finish(Long t,Long id,Map<String,Object> r){try(var doc=Loader.loadPDF(original(t,r));var out=new ByteArrayOutputStream()){var fields=draft(r).fields();for(var row:db.queryForList("SELECT s.values_json,p.recipient_key,CAST(UNIX_TIMESTAMP(s.submitted_at)*1000000 AS SIGNED) AS signed_us FROM signing_submissions s JOIN signing_participants p ON p.id=s.participant_id AND p.tenant_id=s.tenant_id AND p.request_id=s.request_id WHERE s.tenant_id=? AND s.request_id=?",t,id)){var values=json.readTree(row.get("values_json").toString());for(var f:fields){if(!f.recipientId().equals(row.get("recipient_key")))continue;String v=values.path(f.id()).asText("");if(v.isBlank()||f.type().equals("CHECKBOX")&&v.equals("false"))continue;if(f.type().equals("CHECKBOX"))v="X";var page=doc.getPage(f.page()-1);var b=page.getCropBox();float w=b.getWidth(),h=b.getHeight(),x=b.getLowerLeftX(),y=b.getLowerLeftY();int rot=Math.floorMod(page.getRotation(),360);float vw=rot==90||rot==270?h:w,vh=rot==90||rot==270?w:h;Matrix m=switch(rot){case 90->new Matrix(0,1,-1,0,x+w,y);case 180->new Matrix(-1,0,0,-1,x+w,y+h);case 270->new Matrix(0,-1,1,0,x,y+h);default->new Matrix(1,0,0,1,x,y);};try(var cs=new PDPageContentStream(doc,page,PDPageContentStream.AppendMode.APPEND,true,true)){cs.transform(m);float fx = (float)(f.x()*vw);
float fy = (float)((1-f.y()-f.height())*vh);
float fw = (float)(f.width()*vw);
float fh = (float)(f.height()*vh);

boolean signatureField = Set.of("SIGNATURE","INITIALS").contains(f.type());

if(signatureField){
    // Reserve the caption inside the assigned rectangle in rotated display coordinates.
    if(row.get("signed_us") instanceof Number micros){
        float caption=SigningCaption.draw(cs,fromMicros(micros.longValue()),fx,fy,fw,fh);
        fy+=caption;
        fh-=caption;
    }
    float border = Math.min(0.8f, Math.min(fw,fh)*0.05f);
    float padding = Math.min(3f, Math.min(fw,fh)*0.08f);

    cs.saveGraphicsState();
    cs.setStrokingColor(new Color(51,65,85));
    cs.setLineWidth(border);

    cs.addRect(
        fx + border/2,
        fy + border/2,
        fw - border,
        fh - border
    );

    cs.stroke();

    var signature = v.startsWith("data:") ? SignaturePhoto.read(v) : image(v);
    float scale = Math.min((fw - 2 * padding) / signature.getWidth(),
                           (fh - 2 * padding) / signature.getHeight());
    float sw = signature.getWidth() * scale, sh = signature.getHeight() * scale;
    cs.drawImage(LosslessFactory.createFromImage(doc, signature),
        fx + (fw - sw) / 2, fy + (fh - sh) / 2, sw, sh);

    cs.restoreGraphicsState();
}else{
    cs.drawImage(
        LosslessFactory.createFromImage(doc,image(v)),
        fx,fy,fw,fh
    );
}}}}doc.save(out);byte[] bytes=out.toByteArray();check(bytes.length<=40*1024*1024,"Completed PDF too large");db.update("INSERT INTO signing_outputs(tenant_id,request_id,pdf_bytes,sha256) VALUES(?,?,?,?)",t,id,bytes,hash(bytes));}catch(java.io.IOException e){throw new IllegalStateException("PDF generation failed",e);}}
 private String hash(byte[] b){try{return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(b));}catch(Exception e){throw new IllegalStateException(e);}}
 byte[] completed(Long t,Long id){var rows=db.queryForList("SELECT pdf_bytes,sha256 FROM signing_outputs WHERE tenant_id=? AND request_id=?",t,id);if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"No completed PDF (legacy request)");byte[] b=(byte[])rows.get(0).get("pdf_bytes");if(!hash(b).equals(rows.get(0).get("sha256")))throw new IllegalStateException("Output integrity failure");return b;}
}
