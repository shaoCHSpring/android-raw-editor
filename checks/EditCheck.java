import com.raweditor.app.data.EditCodec;
import com.raweditor.app.model.*;
import java.util.List;

// Run with java -ea -cp <compiled Kotlin classes + stdlib> checks/EditCheck.java
class EditCheck {
    public static void main(String[] args) {
        var codec = EditCodec.INSTANCE;
        var original = new EditParameters();
        assert original.equals(codec.decode(null));
        assert original.equals(codec.decode("v1|bad"));
        assert original.equals(codec.decode(codec.encode(original)));
        for (var aspect : CropAspect.values()) {
            for (int turn = 0; turn < 4; turn++) {
                var crop = new CropState(turn, turn % 2 == 0, turn >= 2,
                    new CropRect(.12345678f, .04f, .9f, .88f), aspect);
                var p = original.copy(-3.25f, .21f, -.37f, .5f, .17f, -.08f, .71f,
                    .09f, -.77f, .98f, 2, List.of(new CurvePoint(0,0),
                    new CurvePoint(.6f,.4f), new CurvePoint(1,1)), crop, .47f, -.72f, original.getHsl(), original.getMasks(),original.getFinish());
                String saved = codec.encode(p);
                assert p.equals(codec.decode(saved));
                var legacy = codec.decode(saved.replace("v2|","v1|").replace("|0.47|-0.72|","|"));
                assert legacy.getCrop().equals(crop) && legacy.getCurvePoints().equals(p.getCurvePoints());
                assert legacy.getClarity() == 0 && legacy.getDehaze() == 0;
                assert original.equals(codec.decode(saved + "|"));
                assert original.equals(codec.decode(saved.replace("-3.25","NaN")));
            }
        }
        System.out.println("Edit records passed: 28 crops, all adjustments, invalid data and defaults.");
    }
}
