package com.edu360.api.imports;
import java.io.ByteArrayOutputStream;import java.io.IOException;import java.time.LocalDate;import java.time.format.DateTimeFormatter;import java.util.ArrayList;import java.util.List;
import org.apache.pdfbox.pdmodel.PDDocument;import org.apache.pdfbox.pdmodel.PDPage;import org.apache.pdfbox.pdmodel.PDPageContentStream;import org.apache.pdfbox.pdmodel.common.PDRectangle;import org.apache.pdfbox.pdmodel.font.PDFont;import org.apache.pdfbox.pdmodel.font.PDType1Font;import org.apache.pdfbox.pdmodel.font.Standard14Fonts;import org.springframework.stereotype.Service;
@Service
public class SignInSheetPdfService {
 private static final float LEFT=36f,PAGE_WIDTH=PDRectangle.A4.getWidth();private static final float[] WIDTHS={126f,84f,150f,163f};private static final String[] HEADERS={"Name","Role / class","Sign-in name","Temporary password"};
 private record Row(String[][] cells,int lines,float height){}
 public byte[] generate(String institution,LocalDate date,List<SignInSheetEntry> entries){
  if(entries==null||entries.isEmpty())throw new IllegalArgumentException("No sign-in credentials were created.");
  try(PDDocument doc=new PDDocument()){
   PDFont regular=new PDType1Font(Standard14Fonts.FontName.HELVETICA),bold=new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);List<Row> rows=entries.stream().map(this::layout).toList();int index=0;
   while(index<rows.size()){PDPage page=new PDPage(PDRectangle.A4);doc.addPage(page);try(PDPageContentStream c=new PDPageContentStream(doc,page)){float y=header(c,bold,regular,institution,date);while(index<rows.size()&&y-rows.get(index).height()>=58f){Row row=rows.get(index++);drawRow(c,regular,row,y);y-=row.height();}drawText(c,regular,8f,LEFT,30f,"Confidential. Hand to the person only.");}}
   ByteArrayOutputStream out=new ByteArrayOutputStream();doc.save(out);return out.toByteArray();
  }catch(IOException ex){throw new IllegalStateException("The sign-in sheet PDF could not be generated.",ex);}
 }
 private float header(PDPageContentStream c,PDFont bold,PDFont regular,String institution,LocalDate date)throws IOException{
  drawText(c,bold,15f,LEFT,800f,winAnsi(institution));drawText(c,regular,9f,LEFT,782f,"Sign-in sheet · "+date.format(DateTimeFormatter.ISO_LOCAL_DATE));
  float x=LEFT,y=750f;for(int i=0;i<4;i++){drawText(c,bold,8f,x+3f,y,HEADERS[i]);x+=WIDTHS[i];}c.setLineWidth(.6f);c.moveTo(LEFT,y-7);c.lineTo(PAGE_WIDTH-LEFT,y-7);c.stroke();drawText(c,regular,8f,LEFT,731f,"You must change your password the first time you sign in.");return 715f;
 }
 private Row layout(SignInSheetEntry e){String[] v={e.displayName(),e.roleOrClass(),e.signInName(),e.temporaryPassword()};int[] max={23,15,27,27};String[][] cells=new String[4][];int lines=1;for(int i=0;i<4;i++){cells[i]=wrap(winAnsi(v[i]),max[i]);lines=Math.max(lines,cells[i].length);}return new Row(cells,lines,Math.max(40,lines*10+20));}
 private void drawRow(PDPageContentStream c,PDFont f,Row row,float top)throws IOException{float x=LEFT;for(int col=0;col<4;col++){for(int n=0;n<row.lines();n++){if(n<row.cells()[col].length&&!row.cells()[col][n].isEmpty())drawText(c,f,8f,x+3,top-9-n*10,row.cells()[col][n]);}x+=WIDTHS[col];}drawText(c,f,7f,LEFT,top-row.height()+11f,"You must change your password the first time you sign in.");c.setLineWidth(.25f);c.moveTo(LEFT,top-row.height()+3);c.lineTo(PAGE_WIDTH-LEFT,top-row.height()+3);c.stroke();}
 private void drawText(PDPageContentStream c,PDFont f,float size,float x,float y,String t)throws IOException{c.beginText();c.setFont(f,size);c.newLineAtOffset(x,y);c.showText(t);c.endText();}
 private String[] wrap(String value,int max){String rest=value==null?"":value.trim();List<String> lines=new ArrayList<>();while(!rest.isEmpty()){if(rest.length()<=max){lines.add(rest);rest="";}else{int cut=rest.lastIndexOf(' ',max);if(cut<1)cut=max;lines.add(rest.substring(0,cut));rest=rest.substring(cut).trim();}}return lines.isEmpty()?new String[]{""}:lines.toArray(String[]::new);}
 /** Standard-14 Helvetica is WinAnsi; unsupported glyphs are replaced rather than aborting the import. */
 private String winAnsi(String value){if(value==null)return "";StringBuilder b=new StringBuilder();value.codePoints().forEach(cp->b.append((cp>=32&&cp<=126)||(cp>=160&&cp<=255)?(char)cp:'?'));return b.toString();}
}
