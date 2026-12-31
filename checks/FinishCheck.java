import com.raweditor.app.model.*;
import com.raweditor.app.processing.*;
import com.raweditor.app.data.EditCodec;
import java.util.*;

class FinishCheck {
    public static void main(String[] args) {
        var p = new EditParameters();
        var wheels = List.of(new Wheel(.61f,.55f,0),new Wheel(.1f,.4f,.1f),new Wheel(.85f,.3f,-.2f));
        var f = new Finish(.25f,.6f,.9f,wheels);
        var edit = p.copy(0,0,0,0,0,0,0,0,0,0,2,p.getCurvePoints(),p.getCrop(),0,0,p.getHsl(),p.getMasks(),f);
        var codec = EditCodec.INSTANCE;
        assert edit.equals(codec.decode(codec.encode(edit)));
        var grade = new Grading(wheels);
        int[] ramp={0,0,0,32768,32768,32768,65535,65535,65535};
        grade.apply(ramp,0,3);
        assert ramp[0]==0 && ramp[7]==65535 && ramp[3]>ramp[5];
        int w=135,h=99;
        int[] src=new Random(24).ints(w*h*3,0,65536).toArray();
        int[] dst=new int[src.length], chunks=new int[src.length];
        var filter=DetailFilter.INSTANCE;
        filter.render(src,0,dst,0,w,h,h,f);
        for(int y=0;y<h;y+=7){
            int first=Math.max(0,y-1), end=Math.min(h,y+7);
            int count=Math.min(end+1,h)-first;
            var band=Arrays.copyOfRange(src,first*w*3,(first+count)*w*3);
            filter.render(band,y-first,chunks,y*w*3,w,end-y,count,f);
        }
        assert Arrays.equals(chunks,dst) && !Arrays.equals(src,dst);
        int[] sample=new int[27];Arrays.fill(sample,30000);
        int[] out=new int[27];
        for(int i=12;i<15;i++) sample[i]=32000;
        filter.render(sample,0,out,0,3,3,3,new Finish(0,1,0,wheels));
        assert out[12]<32000 && out[12]>30000;
        filter.render(sample,0,out,0,3,3,3,new Finish(1,0,0,wheels));
        assert out[12]>32000;
        sample[12]=36000;
        filter.render(sample,0,out,0,3,3,3,new Finish(0,0,1,wheels));
        assert out[12]-out[13]<4000;
        for(var aspect:CropAspect.values()) if(aspect.getRatio()!=null) {
            var crop=new CropState();
            for(int j=0;j<4;j++){
                var r=crop.fit(aspect,6000,4000);
                assert Math.abs(r.getAspect()*(j%2==0?1.5:2./3)-aspect.getRatio())<1e-5;
                crop=crop.rotateClockwise();
            }
        }
        System.out.println("Grading, detail, chroma, codec, band boundaries and 28 oriented crops passed");
    }
}
