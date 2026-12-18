"""Regression proof for the interaction of Ring/Bars with HMI+ 1.3 settings."""
import os
from pathlib import Path
import subprocess
import tempfile
import unittest


BAR_GEOMETRY_PROOF = r'''package moi3.performance;
public final class BarGeometryProof {
    static void check(boolean value, String detail) { if(!value) throw new AssertionError(detail); }
    static void near(float actual,float expected,float tolerance,String detail) {
        check(Math.abs(actual-expected)<=tolerance,detail+": "+actual+" != "+expected);
    }
    public static void main(String[] args) {
        int[] widths={570,637,606,606,637,565};
        // Independent, fitted alpha-edge slopes from the factory driving-data bitmaps (identical for skins 1-4).
        float[] slopes={-0.217126f,-0.216488f,-0.216342f,-0.216342f,-0.216488f,-0.216143f};
        for(int slot=0;slot<widths.length;slot++)for(int layout=0;layout<ThemeData.LAYOUTS;layout++) {
            if(layout==ThemeData.ROWS4)continue; // No authored rows4 layout.
            for(boolean dots:new boolean[]{false,true}) {
                float[] fit=new float[4];
                ThemeFit.compute(widths[slot],500,120,slot,true,layout,dots,fit);
                String detail="slot="+slot+" layout="+layout+" dots="+dots;
                ThemeScene scene=new ThemeScene();
                scene.rect(100f,260f,12f,64f,ThemePalette.TRACK);
                scene.transform(fit[0],fit[1],fit[2],fit[3]);
                float[] v=scene.vertices[0];
                near((v[2]-v[0])/(v[3]-v[1]),slopes[slot],0.001f,detail+" left edge");
                near((v[6]-v[4])/(v[7]-v[5]),slopes[slot],0.001f,detail+" right edge");
                near(v[1],v[5],0.001f,detail+" top edge");
                near(v[3],v[7],0.001f,detail+" bottom edge");
                float[] left=ThemeProfile.left(true,layout),right=ThemeProfile.right(true,layout);
                for(int band=0;band<ThemeFit.BANDS;band++) {
                    if(Float.isNaN(left[band]))continue;
                    for(int edge=0;edge<2;edge++) {
                        float y=ThemeFit.DY0+(band+edge)*(ThemeFit.DY1-ThemeFit.DY0)/ThemeFit.BANDS;
                        float yy=fit[0]*y+fit[3];
                        float min=Math.max(ThemeFit.LEFT_A[slot]+ThemeFit.LEFT_B[slot]*yy,ThemeFit.CLIP_LEFT[slot])+ThemeFit.MARGIN_LEFT;
                        float max=Math.min(ThemeFit.RIGHT_A[slot]+ThemeFit.RIGHT_B[slot]*yy,ThemeFit.CLIP_RIGHT[slot])-ThemeFit.MARGIN_RIGHT;
                        if(dots)max=Math.min(max,ThemeFit.DOTS_A[slot]+ThemeFit.DOTS_B[slot]*yy-ThemeFit.MARGIN_DOTS);
                        float origin=ThemeFit.ORIGIN[slot]+fit[1]*y+fit[2];
                        check(origin+fit[0]*left[band]>=min-0.01f,detail+" left clearance");
                        check(origin+fit[0]*(widths[slot]-right[band])<=max+0.01f,detail+" right clearance");
                    }
                }
                ThemeFit.compute(widths[slot],500,120,slot,false,layout,dots,fit);
                near(fit[1],0f,0f,detail+" Ring remains upright");
            }
        }
        System.out.println("Bars follow the factory tile edges in every slot and layout");
    }
}'''


PROOF = r'''package moi3.performance;
import java.util.*;
import java.lang.reflect.*;
public final class OptionalThemeProof {
    static void check(boolean value, String detail) { if(!value) throw new AssertionError(detail); }
    static void near(double a,double b) { check(Math.abs(a-b)<0.01,a+" != "+b); }
    static void put(Map<String,String> feed,String id,String value,String unit) {
        feed.put(id+".state","VALID");feed.put(id+".valid","true");feed.put(id+".supported","true");
        feed.put(id+".raw",value);feed.put(id+".unit",unit);feed.put(id+".count","1");
    }
    static ThemeData read(int kind,PerformancePage.PerformanceItem item) {
        ThemeData data=new ThemeData();
        check(ThemeReadings.fill(kind,item,data,TileText::text,new ThemePalette(),new ThemeReadings.State(),1000),"theme layout "+kind);
        return data;
    }
    static void layout(ThemeData d) {
        for(boolean bars:new boolean[]{false,true})for(int display=0;display<6;display++) {
            int width=new int[]{570,637,606,606,637,565}[display];
            ThemeScene scene=new ThemeScene();ThemePalette palette=new ThemePalette();
            if(bars)ThemeBars.build(scene,d,palette,TileText::text,width);else ThemeRing.build(scene,d,palette,TileText::text,width);
            if(d.layout==ThemeData.MONITOR&&!d.footer.isEmpty()){
                boolean shown=false;for(int i=0;i<scene.labelCount;i++)shown|=scene.labels[i].text.equals(d.footer);
                check(shown,"uptime remains visible in both monitor themes");
            }
            float[] fit=new float[4];ThemeFit.compute(width,500,120,display,bars,d.layout,true,fit);
            scene.transform(fit[0],fit[1],fit[2],fit[3]);check(scene.finite()&&scene.within(width,500,40),"scene fits display "+display);
        }
    }
    static void instrumentFaces() {
        check(ThemeLayouts.instrumentFace(8)&&ThemeLayouts.instrumentFace(VehicleReadings.SHIFT_LIGHT)
            &&ThemeLayouts.instrumentFace(PerformancePage.ANALOG_CLOCK),"Ring instrument artwork layouts");
        check(!ThemeLayouts.instrumentFace(1)&&!ThemeLayouts.instrumentFace(2),"other face routes stay separate");
        for(int layout:new int[]{ThemeData.GMETER,ThemeData.SHIFT,ThemeData.CLOCK}) {
            ThemeData data=new ThemeData();data.begin(layout,1);
            data.cell(0).text="0.36";data.cell(0).unit="g";data.lateral=0.25;data.longitudinal=0.26;
            if(layout==ThemeData.SHIFT){
                data.cell(0).text="3500";data.cell(0).unit="rpm";data.cell(0).min=0;data.cell(0).max=8000;
                data.cell(0).value=3500;data.cell(0).minText="0";data.cell(0).maxText="8";
                data.speedText="82";data.speedUnit="km/h";
            } else if(layout==ThemeData.CLOCK){data.clockText="14:27";data.clockSecond=52045;data.clockSeconds="25";}
            String main=layout==ThemeData.SHIFT?data.speedText:layout==ThemeData.CLOCK?data.clockText:data.cell(0).text;
            for(DialFace face:new DialFace[]{DialFace.AUDI_4,DialFace.MONITOR_GRAY})for(int width:new int[]{570,637,606,565}) {
                ThemeScene scene=new ThemeScene();
                int size=DialLayout.size(width,500,120);
                float cx=width/2f,cy=DialLayout.y(500,120,size)+size/2f;
                ThemeRing.buildInstrumentFace(scene,data,new ThemePalette(),face,cx,cy,size);
                boolean shown=false;for(int i=0;i<scene.labelCount;i++)shown|=scene.labels[i].text.equals(main);
                check(shown&&scene.finite()&&scene.within(width,500,0)&&scene.dropped==0,"instrument face "+layout+"/"+face+"/"+width);
                if(layout==ThemeData.GMETER){
                    float minX=Float.POSITIVE_INFINITY,maxX=Float.NEGATIVE_INFINITY,minY=minX,maxY=maxX;
                    for(int layer=0;layer<scene.layers;layer++)if(scene.colors[layer]==0xFF686872){
                        for(int i=0;i<scene.used[layer];i+=2){
                            minX=Math.min(minX,scene.vertices[layer][i]);maxX=Math.max(maxX,scene.vertices[layer][i]);
                            minY=Math.min(minY,scene.vertices[layer][i+1]);maxY=Math.max(maxY,scene.vertices[layer][i+1]);
                        }
                    }
                    near((minX+maxX)/2f,cx);near((minY+maxY)/2f,cy);
                    for(int i=0;i<scene.labelCount;i++)if(scene.labels[i].text.equals(main))
                        check(scene.labels[i].base-scene.labels[i].size*ThemeScene.ASCENT>cy+100f*size/ThemeRing.FACE_REF,
                            "G-meter reading clears the inset rim");
                }
            }
        }
        for(int display=0;display<6;display++) {
            double lean=Math.tan(Math.toRadians(PerformancePage.tyreSlantAngle(display)));
            near(lean,ThemeFit.SHEAR[display]);
            check(PerformancePage.tyreLeanOffset(display,-65)>0&&PerformancePage.tyreLeanOffset(display,65)<0,
                "front and rear tyre readouts follow the slanted car");
            int width=new int[]{570,637,606,606,637,565}[display];
            int canvas=new int[]{675,637,606,606,637,765}[display];
            int viewOffset=DialLayout.itemOffset(canvas,width);
            int center=width/2-viewOffset+(display==0?-24:display==5?24:0);
            int room=PerformancePage.tyreReadoutWidth(display,center,viewOffset,500);
            check(room>=140&&room<=184,"pressure readout room in display "+display+": "+room);
        }
    }
    public static void main(String[] args)throws Exception {
        check(TileThemeSettings.tileTheme()==0&&TileThemeSettings.stateColors()==0,"default Standard and Traffic Light");
        Map<String,String> feed=new HashMap<>();feed.put("schema","1");feed.put("origin","HMI");
        put(feed,"sport.power","100","kW");put(feed,"rsi.engine.power","100","kW");
        put(feed,"dsi.vehicleSpeed","81","km/h");put(feed,"dsi.clusterSpeed","86","km/h");put(feed,"rpm","2850","1/min");
        put(feed,"oil","96","C");put(feed,"gearbox","82","C");put(feed,"coolant","90","C");
        LiveTileSource.dialFeed=feed;PerformancePage.values=PerformanceValues.fromFeed(feed,true);
        for(int mode=1;mode<=2;mode++) {
            TileThemeSettings.setTileTheme(mode);TileThemeSettings.setStateColors(1);
            TileThemeSettings.setPowerUnit(0);
            check(read(9,null).cell(0).unit.equals("kW"),"kW default");
            TileThemeSettings.setPowerUnit(1);
            for(int kind:new int[]{9,VehicleReadings.RSI_POWER}) {
                ThemeData power=read(kind,null);check(power.cell(0).unit.equals("hp"),"horsepower "+kind);
                near(power.cell(0).value,DisplayUnits.horsepower(100));near(power.cell(0).max,DisplayUnits.horsepower(300));
                layout(power);
            }
            check(read(VehicleReadings.REAL_SPEED,null).cell(0).text.equals("81"),"real dial");
            check(read(VehicleReadings.CLUSTER_SPEED,null).cell(0).text.equals("86"),"cluster dial");
            // The shift data adapter only reads shiftStage. The factory renderer is tested separately.
            Class<?> unsafeClass=Class.forName("sun.misc.Unsafe");Field field=unsafeClass.getDeclaredField("theUnsafe");field.setAccessible(true);
            PerformancePage.PerformanceItem item=(PerformancePage.PerformanceItem)unsafeClass.getMethod("allocateInstance",Class.class).invoke(field.get(null),PerformancePage.PerformanceItem.class);
            TileThemeSettings.setShiftSpeedSource(0);check(read(VehicleReadings.SHIFT_LIGHT,item).speedText.equals("81"),"shift real");
            TileThemeSettings.setShiftSpeedSource(1);check(read(VehicleReadings.SHIFT_LIGHT,item).speedText.equals("86"),"shift cluster");
            ThemeData temperatures=read(PerformancePage.TEMPERATURE_SUMMARY,null);
            check(temperatures.cell(0).unit.equals("\u00b0C"),"temperature fallback");layout(temperatures);
            TileThemeSettings.setLaunchSpeedSource(1);check(TileThemeSettings.launchSpeedKind()==VehicleReadings.CLUSTER_SPEED,"launch independent choice");
            check(TileThemeSettings.stateColors()==1,"state colors survive other settings");
        }
        ThemeData monitor=new ThemeData();monitor.begin(ThemeData.MONITOR,4);
        String[] metric={"CPU","Memory","Storage","HMI Java heap"};
        for(int i=0;i<4;i++){ThemeData.Cell cell=monitor.cell(i);cell.label=metric[i];cell.text="40";cell.value=40;cell.unit="%";cell.max=100;}
        monitor.footer="Uptime 02:16:51";layout(monitor);
        instrumentFaces();
        check(TileThemeSettings.reset(),"clear custom tile settings");
        check(TileThemeSettings.tileTheme()==0&&TileThemeSettings.stateColors()==0&&!TileThemeSettings.powerInHorsepower(),"theme and units reset");
        check(TileThemeSettings.shiftSpeedKind()==VehicleReadings.REAL_SPEED&&TileThemeSettings.launchSpeedKind()==VehicleReadings.REAL_SPEED,"speed choices reset");
        System.out.println("Optional theme regression proof passed");
    }
}'''


class OptionalThemeTest(unittest.TestCase):
    def test_bar_slant_follows_factory_edges(self):
        source = Path(__file__).resolve().parents[1] / 'overlay/performance/src/moi3/performance'
        with tempfile.TemporaryDirectory() as name:
            proof = Path(name) / 'BarGeometryProof.java'
            proof.write_text(BAR_GEOMETRY_PROOF, encoding='utf-8')
            classes = ['ThemeData', 'ThemeFit', 'ThemeProfile', 'ThemeScene', 'ThemePalette']
            subprocess.run(['javac', '--release', '8', '-encoding', 'UTF-8', '-d', name, str(proof),
                            *[str(source / (cls + '.java')) for cls in classes]], check=True)
            subprocess.run(['java', '-Xverify:all', '-cp', name, 'moi3.performance.BarGeometryProof'], check=True)

    def test_theme_respects_speed_power_temperature_and_reset(self):
        candidate = os.environ.get('MOI3_NATIVE_SIMULATOR')
        if not candidate or not Path(candidate).is_file():
            self.skipTest('Set MOI3_NATIVE_SIMULATOR to the integrated simulator JAR')
        dump = Path(os.environ.get('MOI3_DUMP', 'C:/Cupra Dump' if os.name == 'nt' else '/mnt/c/Cupra Dump'))
        deps = [dump / p for p in ('vw/hmi/jar/MIBHMI-STD-H42.325.153-bin.jar', 'lge/hmi/jar/MIBHMI-DSI.jar', 'vw/hmi/lib/osgi.jar')]
        cp = os.pathsep.join(map(str, [candidate, *deps]))
        with tempfile.TemporaryDirectory() as name:
            root = Path(name)
            java = root / 'OptionalThemeProof.java'
            java.write_text(PROOF, encoding='utf-8')
            subprocess.run(['javac', '--release', '8', '-encoding', 'UTF-8', '-cp', cp, '-d', name, str(java)], check=True)
            subprocess.run(['java', '-Xverify:all', '-Dmoi3.oncar=true', '-Dmoi3.tile.theme.file=' + str(root / 'tile-theme.properties'), '-cp', name + os.pathsep + cp, 'moi3.performance.OptionalThemeProof'], check=True)


if __name__ == '__main__':
    unittest.main()
