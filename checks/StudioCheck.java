import com.raweditor.app.model.*;
import com.raweditor.app.processing.Radial;
import com.raweditor.app.data.EditCodec;
import java.util.List;

class StudioCheck {
    public static void main(String[] args){
        var p=new EditParameters();
        for(float amount:new float[]{-1,-.45f,0,.45f,1}){
            var lens=new Radial(amount,6000,4000);
            for(int i=0;i<=20;i++) for(int j=0;j<=20;j++){
                var point=lens.source(i/20f,j/20f);
                float x=point.getX()*2-1,y=point.getY()*2-1;
                assert Math.abs(x*lens.factor(x,y)-(i/10f-1))<.0001;
                assert Math.abs(y*lens.factor(x,y)-(j/10f-1))<.0001;
            }
            var crop=new CropState(1,true,false,null,CropAspect.Free,7f,.2f,.3f,amount);
            for(String name:List.of("天空|霓虹,🌇","")){
                var m=new LocalMask(MaskKind.Linear,.5f,.5f,.8f,.8f,.5f,.2f,.5f,0,false,1,0,0,List.of(),Combine.Independent,name,.55f);
                var edit=p.copy(0,0,0,0,0,0,0,0,0,0,2,p.getCurvePoints(),crop,0,0,p.getHsl(),List.of(m),p.getFinish());
                var code=EditCodec.INSTANCE.encode(edit);
                assert code.startsWith("v8|") && EditCodec.INSTANCE.decode(code).equals(edit);
            }
        }
        System.out.println("Lens mapping and v8 mask persistence passed.");
    }
}
