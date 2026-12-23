import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** Render the launcher mark and an original decorative curve, with no market data. */
public class StoreArt {
    static void quality(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,RenderingHints.VALUE_FRACTIONALMETRICS_ON);
    }
    static void mark(Graphics2D g,int x,int y,int side,boolean icon) {
        Graphics2D tile=(Graphics2D)g.create();
        tile.translate(x,y);
        tile.scale(side/512.,side/512.);
        tile.setPaint(new GradientPaint(20,0,new Color(0x477EFF),400,512,new Color(0x1640C8)));
        tile.fillRoundRect(0,0,512,512,icon?0:138,icon?0:138);
        tile.setStroke(new BasicStroke(54,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        int[] colors={0xA8C3FF,0xD0DFFF,0xFFFFFF}, top={59,48,36};
        for(int i=0;i<3;i++) {
            int cx=256+(i-1)*104;
            tile.setColor(new Color(colors[i]));
            tile.drawLine(cx,352,cx,352-6*(69-top[i]));
        }
        tile.dispose();
    }

    public static void main(String[] args) throws Exception {
        File dir=new File(args[1]);
        dir.mkdirs();
        Font face=Font.createFont(Font.TRUETYPE_FONT,new File(args[0]));
        BufferedImage icon=new BufferedImage(512,512,BufferedImage.TYPE_INT_ARGB);
        Graphics2D g=icon.createGraphics();
        quality(g);
        mark(g,0,0,512,true);
        g.dispose();
        ImageIO.write(icon,"PNG",new File(dir,"TickerNest-icon.png"));

        BufferedImage feature=new BufferedImage(1024,500,BufferedImage.TYPE_INT_RGB);
        g=feature.createGraphics();
        quality(g);
        g.setPaint(new GradientPaint(60,0,new Color(0x0F1B35),1024,290,new Color(0x0B214F)));
        g.fillRect(0,0,1024,500);
        g.setPaint(new RadialGradientPaint(875,360,444,new float[]{0,1},
                new Color[]{new Color(0x154DCA),new Color(0x00154DCA,true)}));
        g.fillRect(0,0,1024,500);
        for(int x=388;x<1050;x+=32) for(int y=12;y<512;y+=32) {
            g.setColor(new Color(190,214,255,Math.min(85,(x-388)/5)));
            g.fillOval(x,y,2,2);
        }
        int[] xs={410,488,534,600,644,700,740,804,853,926,988,1050};
        int[] ys={464,413,424,327,353,247,276,180,220,106,148,37};
        Path2D path=new Path2D.Float();
        path.moveTo(xs[0],ys[0]);
        for(int i=1;i<xs.length-1;i++) {
            double x=xs[i],y=ys[i];
            path.lineTo(x+.18*(xs[i-1]-x),y+.18*(ys[i-1]-y));
            path.quadTo(x,y,x+.18*(xs[i+1]-x),y+.18*(ys[i+1]-y));
        }
        path.lineTo(xs[xs.length-1],ys[ys.length-1]);
        for(int n=24;n>=0;n--) {
            Graphics2D line=(Graphics2D)g.create();
            line.translate(n*-1.8,n*14.5);
            line.setStroke(new BasicStroke(n==0?6f:1.6f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
            line.setPaint(new GradientPaint(422,0,new Color(0,110,255,0),900,0,
                    n==0?new Color(0x7EFFE1):new Color(108,194,255,Math.max(20,156-n*6))));
            line.draw(path);
            line.dispose();
        }
        g.setColor(new Color(0x303661BD,true));
        g.fillOval(776,159,56,56);
        g.setColor(new Color(0x7EFFE1));
        g.fillOval(791,174,26,26);
        g.setColor(new Color(0x123A7C));
        g.fillOval(798,181,12,12);
        mark(g,84,109,83,false);
        g.setColor(Color.WHITE);
        g.setFont(face.deriveFont(Font.BOLD,81f));
        g.drawString("TickerNest",80,284);
        g.setColor(new Color(0xBED1FA));
        g.setFont(face.deriveFont(32f));
        g.drawString("Indian stocks and indices",85,345);
        g.dispose();
        ImageIO.write(feature,"PNG",new File(dir,"TickerNest-feature.png"));
    }
}
