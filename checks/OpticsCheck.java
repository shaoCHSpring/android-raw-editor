import com.raweditor.app.data.EditCodec;
import com.raweditor.app.model.*;
import com.raweditor.app.processing.*;
import java.util.*;

class OpticsCheck {
    public static void main(String[] args){
        var base=new EditParameters();
        for(int k=0;k<10;k++){
            var o=new ArrayList<Float>(Collections.nCopies(10,0f));
            o.set(k,1f);
            var f=new Finish(0,0,0,base.getFinish().getWheels(),0,0,.35f,o);
            var p=base.copy(0,0,0,0,0,0,0,0,0,0,2,base.getCurvePoints(),base.getCrop(),0,0,base.getHsl(),base.getMasks(),f);
            var code=EditCodec.INSTANCE.encode(p);
            assert code.startsWith("v9|");
            assert EditCodec.INSTANCE.decode(code).equals(p);
            assert !p.isToneNeutral();
            var src=new int[75];
            Arrays.fill(src,27000);
            int i=36;
            if(k<9) {
                src[i]=k==7?9000:46000;
                src[i+1]=k==7?58000:3000;
                src[i+2]=37000;
                // Exercise a patch dominated by the primary being calibrated.
                if(k<6){
                    Arrays.fill(src,i,i+3,18000);
                    src[i+k/2]=44000;
                }
            }
            var out=src.clone();
            if(f.getDetail())DetailFilter.INSTANCE.render(src,0,out,0,5,5,5,f);
            new FilmEffects(p,5,5).apply(out,0,0,5);
            assert !Arrays.equals(src,out):k;
            if(k==9)assert out[0]>src[0] && out[i]==src[i];
            for(int c:out)assert c>=0 && c<=65535;
        }
        System.out.println("10 optics adjustments and v9 codec passed");
    }
}
