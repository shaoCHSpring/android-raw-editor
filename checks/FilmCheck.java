import com.raweditor.app.data.EditCodec;
import com.raweditor.app.model.*;
import com.raweditor.app.processing.FilmEffects;
import java.util.*;

class FilmCheck {
    static EditParameters edit(CropState crop,float vignette,float grain) {
        var p = new EditParameters();
        var f = new Finish(.2f,.3f,.4f,p.getFinish().getWheels(),vignette,grain,.4f);
        return p.copy(0,0,0,0,0,0,0,0,0,0,2,p.getCurvePoints(),crop,0,0,p.getHsl(),p.getMasks(),f);
    }
    public static void main(String[] args) {
        var codec=EditCodec.INSTANCE;
        int w=201,h=101;
        for(int turn=0;turn<4;turn++) for(int flip=0;flip<4;flip++){
            var crop=new CropState(turn,(flip&1)!=0,(flip&2)!=0,new CropRect(0,0,.4f,.6f),CropAspect.Free);
            var p=edit(crop,-1,0);
            assert codec.decode(codec.encode(p)).equals(p);
            int[] rgb=new int[w*h*3];
            Arrays.fill(rgb,32768);
            new FilmEffects(p,w,h).apply(rgb,0,0,h);
            float x=crop.getFlipH()?.8f:.2f,y=crop.getFlipV()?.7f:.3f;
            for(int j=0;j<turn;j++){float a=x;x=y;y=1-a;}
            assert rgb[3*((int)(y*h)*w+(int)(x*w))]==32768;
            assert rgb[3*((int)((1-y)*h)*w+(int)((1-x)*w))]<20000;
        }
        var p=edit(new CropState(),0,.8f);
        var filter=new FilmEffects(p,w,h);
        int[] a=new int[w*h*3];
        Arrays.fill(a,32768);
        int[] b=a.clone();
        filter.apply(a,0,0,h);
        for(int y=0;y<h;y+=13) {
            int count=Math.min(13,h-y);
            int[] rows=new int[count*w*3]; Arrays.fill(rows,32768);
            filter.apply(rows,0,y,count);
            System.arraycopy(rows,0,b,y*w*3,rows.length);
        }
        assert Arrays.equals(a,b);
        assert Arrays.stream(a).max().getAsInt()>35000;
        for(int i=0;i<a.length;i+=3) assert a[i]==a[i+1] && a[i]==a[i+2];
        System.out.println("16 vignette orientations, records, stable monochrome grain and bands passed");
    }
}
