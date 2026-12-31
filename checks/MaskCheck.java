import com.raweditor.app.model.*;
import com.raweditor.app.data.EditCodec;
import com.raweditor.app.processing.*;
import java.util.*;

class MaskCheck {
    static LocalMask make(MaskKind kind,boolean inverse,boolean erase){
        var strokes=new ArrayList<BrushStroke>();
        if(kind==MaskKind.Brush) {
            strokes.add(new BrushStroke(.1f,false,List.of(new StrokePoint(.2f,.5f),new StrokePoint(.8f,.5f))));
            if(erase) strokes.add(new BrushStroke(.05f,true,List.of(new StrokePoint(.5f,.5f))));
        }
        return new LocalMask(kind,.5f,.5f,.8f,.8f,.5f,.2f,.5f,0xff0000,inverse,1f,0,0,strokes);
    }
    static EditParameters edit(List<LocalMask> masks) {
        var p=new EditParameters();
        return p.copy(0,0,0,0,0,0,0,0,0,0,2,p.getCurvePoints(),p.getCrop(),0,0,p.getHsl(),masks,p.getFinish());
    }
    public static void main(String[] args) {
        int w=203,h=113;
        var all=new ArrayList<LocalMask>();
        for(var kind:MaskKind.values()){
            var mask=make(kind,false,false);
            all.add(mask);
            var field=new MaskField(mask,w,h,512);
            var inv=new MaskField(make(kind,true,false),w,h,512);
            float r=kind==MaskKind.Color?1f:.5f,g=kind==MaskKind.Color?0:.5f;
            assert field.weight(.5f,.5f,r,g,g)>.99f : kind;
            assert field.weight(.98f,.98f,0,0,0)<.01f : kind;
            for(int i=0;i<=100;i++){
                float x=i*.01f;
                assert Math.abs(1-field.weight(x,.6f,r,g,g)-inv.weight(x,.6f,r,g,g))<1e-5;
            }
        }
        var erased=new MaskField(make(MaskKind.Brush,false,true),w,h,512);
        assert erased.weight(.5f,.5f,0,0,0)<.05f;
        assert erased.weight(.3f,.5f,0,0,0)>.99f;
        var p=edit(all);
        var codec=EditCodec.INSTANCE;
        assert p.equals(codec.decode(codec.encode(p)));
        assert !p.isToneNeutral();
        var processor=MaskProcessor.Companion.build(p,w,h);
        int[] src=new Random(23).ints(w*h*3,0,65536).toArray();
        int[] whole=src.clone(),segments=src.clone();
        processor.apply(whole,0,0,h);
        for(int y=0;y<h;y+=11){
            int count=Math.min(h-y,11);
            int[] band=Arrays.copyOfRange(src,y*w*3,(y+count)*w*3);
            processor.apply(band,0,y,count);
            System.arraycopy(band,0,segments,y*w*3,band.length);
        }
        assert Arrays.equals(whole,segments) && !Arrays.equals(whole,src);
        for(int c:whole) assert c>=0 && c<=65535;
        System.out.println("All mask types, inversion, brush eraser, records and banded rendering passed.");
    }
}
