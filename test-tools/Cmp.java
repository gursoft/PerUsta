import com.perustasi.core.*; import javax.imageio.ImageIO; import java.awt.image.BufferedImage; import java.io.*; import java.nio.file.*; import java.util.*;
public class Cmp { public static void main(String[] a) throws Exception {
 TileDetector det=new TileDetector(new DigitTemplates(new AwtGlyphRenderer()));
 File[] pngs=new File(a[0]).listFiles((d,n)->n.endsWith(".png")); Arrays.sort(pngs);
 int T=0,C=0,F=0,X=0;
 for(File f:pngs){ BufferedImage im=ImageIO.read(f); int w=im.getWidth(),h=im.getHeight();
  TileDetector.Result r=det.detect(im.getRGB(0,0,w,h,null,0,w),w,h);
  Map<String,Integer> got=new TreeMap<>(); for(TileDetector.DetectedTile t:r.tiles){String k=t.fake?"F":(t.color<0?"?":"RYBK".substring(t.color,t.color+1))+(t.number==0?"?":t.number); got.merge(k,1,Integer::sum);}
  Map<String,Integer> exp=new TreeMap<>(); int n=0; for(String l:Files.readAllLines(new File(f.getPath().replace(".png",".txt")).toPath())){ if(l.trim().isEmpty())continue; exp.merge(l.split(" ")[2],1,Integer::sum); n++; }
  int ok=0; List<String> miss=new ArrayList<>(),extra=new ArrayList<>();
  for(String k:exp.keySet()){int e=exp.get(k),g=got.getOrDefault(k,0);ok+=Math.min(e,g);for(int i=g;i<e;i++)miss.add(k);}
  for(String k:got.keySet()){int e=exp.getOrDefault(k,0),g=got.get(k);for(int i=e;i<g;i++)extra.add(k);}
  T+=n;C+=ok;F+=r.tiles.size(); X+=extra.size();
  System.out.printf("%s truth=%d det=%d ok=%d  missing=%s extra=%s%n",f.getName(),n,r.tiles.size(),ok,miss,extra);
 }
 System.out.printf("TOPLAM truth=%d det=%d ok=%d (%.0f%%) fazla=%d%n",T,F,C,100.0*C/T,X);
}}
