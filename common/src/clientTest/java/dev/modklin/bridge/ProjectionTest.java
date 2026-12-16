package dev.modklin.bridge;

import com.mojang.math.Vector4f;
import org.junit.Test;
import static org.junit.Assert.*;

public class ProjectionTest {
    @Test public void guiOriginIsUpperLeftBeforeReadback() {
        for (int height : new int[]{16,54,62}) {
            var projection = Capture.guiProjection(116,height);
            var top = new Vector4f(0,0,0,1);
            var bottom = new Vector4f(116,height,0,1);
            top.transform(projection);
            bottom.transform(projection);
            assertEquals(1,top.y(),0.00001);
            assertEquals(-1,bottom.y(),0.00001);
        }
    }
}
