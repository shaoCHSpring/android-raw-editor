import com.raweditor.app.data.EditCodec;
import com.raweditor.app.model.*;
import com.raweditor.app.processing.*;
import java.util.*;

class MixerCheck {
    static EditParameters edit(int index, float h, float s, float l) {
        var p = new EditParameters();
        var bands = new ArrayList<>(p.getHsl());
        bands.set(index, new HslBand(h,s,l));
        return p.copy(0,0,0,0,0,0,0,0,0,0,2,p.getCurvePoints(),p.getCrop(),0,0,bands,p.getMasks(),p.getFinish());
    }
    public static void main(String[] args) {
        var original = new EditParameters();
        var red = edit(0,0,-1,0);
        var tone = (ToneProcessor.RowTone)ToneProcessor.INSTANCE.prepare(red,null);
        int[] pixels = {999,65535,0,0,0,0,65535,157,157,157,999};
        tone.apply(pixels,1,3);
        assert Arrays.equals(pixels,new int[]{999,32768,32768,32768,0,0,65535,157,157,157,999});
        var orange = edit(0,1,0,0);
        int[] seam = {65535,1,0,65535,0,1};
        new ColorMixer(orange.getHsl()).apply(seam,0,2);
        assert seam[1] > 32760 && Math.abs(seam[1]-seam[4]) < 4;
        Random random = new Random(22);
        for(int i=0;i<8;i++) for(float sign:new float[]{1,-1}) {
            var p = edit(i,sign,sign,sign);
            var codec = EditCodec.INSTANCE;
            assert p.equals(codec.decode(codec.encode(p)));
            int[] rgb = random.ints(30000,0,65536).toArray();
            new ColorMixer(p.getHsl()).apply(rgb,0,10000);
            for(int v:rgb) assert v>=0 && v<=65535;
        }
        var history = new EditHistory();
        history.begin();
        history.record(original,red);
        history.record(red,orange);
        history.end(orange);
        assert history.undo(orange).equals(original);
        assert !history.getCanUndo() && history.getCanRedo();
        assert history.redo(original).equals(orange);
        history.undo(orange);
        history.record(original,red);
        assert !history.getCanRedo();
        history.begin();
        history.record(red,original);
        history.record(original,red);
        history.end(red);
        assert history.undo(red).equals(original);
        var current = original;
        for(int i=1;i<=70;i++){
            var next=edit(3,0,0,i/100f);
            history.record(current,next);
            current=next;
        }
        for(int i=0;i<50;i++) current=history.undo(current);
        assert current.equals(edit(3,0,0,.2f)) && !history.getCanUndo();
        System.out.println("8 HSL ranges, hue seam, isolation, codec, undo/redo and history limit passed.");
    }
}
