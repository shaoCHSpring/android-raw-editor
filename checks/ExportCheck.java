import com.raweditor.app.data.*;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.*;
import java.util.*;
class ExportCheck {
    public static void main(String[] args) throws Exception {
        var info = new RawFileInfo(6000,4000,6,1250,2,580,3,"IMG.CR3","sample",1700000000000L,280,2000,"Canon","Test camera","Test lens");
        byte[] exif = PhotoExif.INSTANCE.encode(info, 1080,720);
        var bb = ByteBuffer.wrap(exif).order(ByteOrder.LITTLE_ENDIAN);
        assert bb.getInt(4)==8;
        int start=8;
        for(int pass=0;pass<2;pass++){
            int next=0, total=bb.getShort(start);
            for(int i=0;i<total;i++){
                int pos=start+2+i*12, tag=bb.getShort(pos)&65535, value=bb.getInt(pos+8);
                assert tag!=0x8825;
                switch(tag){
                    case 0x8769: next=value; break;
                    case 0x112: assert value==1; break;
                    case 0x8827: assert value==1250; break;
                    case 0xa002: assert value==1080; break;
                    case 0xa003: assert value==720; break;
                    case 0x829a: assert bb.getInt(value)==2000 && bb.getInt(value+4)==1000000; break;
                    case 0xa434: assert new String(exif,value,9).equals("Test lens"); break;
                }
            }
            if(pass==0) assert next>0;
            start=next;
        }
        ImageIO.setUseCache(false);
        var jpeg=new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(32,32,BufferedImage.TYPE_INT_RGB),"jpeg",jpeg);
        var out=new ByteArrayOutputStream();
        var stream=new PhotoExif.JpegStream(out,exif);
        byte[] bytes=jpeg.toByteArray();
        stream.write(bytes[0]); stream.write(bytes,1,bytes.length-1);
        assert ImageIO.read(new ByteArrayInputStream(out.toByteArray())).getWidth()==32;
        assert Arrays.equals(exif,Arrays.copyOfRange(out.toByteArray(),12,12+exif.length));
        var opts=new ExportOptions(ExportFormat.Jpeg,95,1080,"../My:Photo","mark",true,2,FrameStyle.None);
        assert opts.filename("x.cr3").equals("_My_Photo_002.jpg");
        System.out.println("EXIF fields, JPEG stream and file names passed");
    }
}
