import com.veniilocal.MapZones;
import java.util.Arrays;
public class MapZonesSelfTest {
    static void check(boolean b) { if (!b) throw new AssertionError(); }
    public static void main(String[] args) {
        MapZones.Zone z = new MapZones.Zone("Salon, entrée",3,2,1,0,5,4);
        check(z.left==1 && z.top==0 && z.right==4 && z.bottom==3);
        check(Arrays.equals(z.display(5,4,0),new float[]{.2f,0,.8f,.75f}));
        check(Arrays.equals(z.display(5,4,1),new float[]{.25f,.2f,1,.8f}));
        check(Math.abs(z.display(5,4,2)[0]-.2f)<.00001f);
        check(Math.abs(z.display(5,4,3)[1]-.2f)<.00001f);
        check(MapZones.decode(MapZones.encode(Arrays.asList(z)),5,4).get(0).name.equals(z.name));
        check(MapZones.decode(MapZones.encode(Arrays.asList(z)),2,2).isEmpty());
        byte[] a=new byte[20];
        String id=MapZones.fingerprint(a,5,4,Double.NaN,0,0);
        check(!id.equals(MapZones.fingerprint(a,4,5,Double.NaN,0,0)));
        check(!id.equals(MapZones.fingerprint(a,5,4,Double.NaN,1,0)));
        a[0]=1; check(!id.equals(MapZones.fingerprint(a,5,4,Double.NaN,0,0)));
        System.out.println("MapZonesSelfTest OK");
    }
}
