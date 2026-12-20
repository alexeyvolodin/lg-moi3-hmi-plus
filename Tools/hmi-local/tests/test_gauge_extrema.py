from pathlib import Path
import shutil,subprocess,tempfile,unittest
SRC=Path(__file__).resolve().parents[1]/'overlay/performance/src/moi3/performance'
@unittest.skipUnless(shutil.which('javac') and shutil.which('java'),'JDK required')
class GaugeExtremaTest(unittest.TestCase):
 def test_observed_extrema_units_direction_missing_and_geometry(self):
  with tempfile.TemporaryDirectory() as t:
   p=Path(t);h=p/'ExtremaProof.java'
   h.write_text(r'''package moi3.performance;
import java.util.*;
public class ExtremaProof {
 static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
 static void near(double a,double b){check(Math.abs(a-b)<1e-8,a+" != "+b);}
 static Map<String,String> feed(String id,String unit,String low,String high){
  Map<String,String> f=new HashMap<>();f.put("schema","1");f.put("origin","HMI");f.put(id+".raw",low);f.put(id+".unit",unit);f.put(id+".valid","true");f.put(id+".supported","true");f.put(id+".state","VALID");f.put(id+".count","2");f.put(id+".minimum",low);f.put(id+".maximum",high);return f;
 }
 public static void main(String[] args){
  Map<String,String> f=feed("voltage","?","11","15");double[] x=GaugeExtrema.fractions(f,"voltage");near(x[0],11.0/16);near(x[1],15.0/16);
  f.remove("voltage.minimum");f.put("voltage.scale.min","0");check(Double.isNaN(GaugeExtrema.fractions(f,"voltage")[0]),"scale limit is not an observed minimum");
  f.put("origin","SIMULATOR");check(Double.isNaN(GaugeExtrema.fractions(f,"voltage")[1]),"no simulator data labelled as vehicle extrema");
  f=feed("oil","enum:0","50","100");f.put("temperature.preference","F");f.put("oil.scale.min","40");f.put("oil.scale.max","140");f.put("oil.scale.unit","C");x=GaugeExtrema.fractions(f,"oil_temp");near(x[0],.1);near(x[1],.6);
  f=feed("oil","enum:1","122","212");f.put("oil.scale.min","104");f.put("oil.scale.max","284");f.put("oil.scale.unit","F");
  PerformanceValues values=PerformanceValues.fromFeed(f,true);
  check("50".equals(values.temperature("oil"))&&"\u00b0C".equals(values.temperatureUnit()),"Missing preference uses labelled Celsius");
  near(values.temperatureRange("oil")[0],40);near(values.temperatureRange("oil")[1],140);
  near(values.peakFraction("oil",40,140),.6);x=GaugeExtrema.fractions(f,"oil_temp");near(x[0],.1);near(x[1],.6);
  f.put("oil.unit","?");check("--".equals(PerformanceValues.temperature(f,"oil")),"Unknown source unit still shows unavailable");
  f.put("oil.unit","C");f.put("oil.state","INVALID");check("--".equals(PerformanceValues.temperature(f,"oil")),"Invalid source still shows unavailable");
  f=feed("yaw","degree/s","-30","30");x=GaugeExtrema.fractions(f,"yaw");near(x[0],.25);near(x[1],.75);
  f=feed("steeringWheelAngle","degree","-400","400");x=GaugeExtrema.fractions(f,"steering");near(x[0],.75);near(x[1],.25);
  f=feed("frontWheelAngle","degree","-27","27");x=GaugeExtrema.fractions(f,"wheel_angle");near(x[0],.75);near(x[1],.25);
  f=feed("brakePressure","bar","0","150");x=GaugeExtrema.fractions(f,"brake_pressure");near(x[0],0);near(x[1],.5);
  f=feed("acceleratorPosition","percent","0","100");x=GaugeExtrema.fractions(f,"accelerator");near(x[0],0);near(x[1],1);
  f=feed("soc","percent","0","100");x=GaugeExtrema.fractions(f,"soc");near(x[0],0);near(x[1],1);
  f.put("soc.unit","kW");check(Double.isNaN(GaugeExtrema.fractions(f,"soc")[0]),"wrong unit");
  f=feed("elec","kWh_per_100km","-25","25");x=GaugeExtrema.fractions(f,"electric");near(x[0],.25);near(x[1],.75);
  f=feed("sport.pressure","bar",".6","2.4");x=GaugeExtrema.fractions(f,"boost");near(x[0],.2);near(x[1],.8);
  f=feed("sport.power","kW","0","300");x=GaugeExtrema.fractions(f,"power");near(x[0],0);near(x[1],1);
  check(Double.isNaN(GaugeExtrema.fractions(f,"gmeter")[0]),"component peaks cannot invent a vector peak");
  for(String name:new String[]{"voltage","steering","yaw"})for(int size:new int[]{200,400}){
   Map<String,String> color=new HashMap<>();color.put("needle.color","#2E8BFF");
   VectorDial d=new VectorDial(ThemeStyle.parse("design.size=272.2").withOverrides(color),name,size);
   java.util.List<VectorDial.Shape> marks=d.extrema(.2,.8);check(marks.size()==2,"two markers");
   check(marks.get(1).argb==0xFF2E8BFF,"maximum follows pointer colour");
   for(VectorDial.Shape mark:marks){check(!mark.closed&&mark.points()==2,"short clean tick");for(int i=0;i<mark.pts.length;i+=2)check(Math.hypot(mark.pts[i],mark.pts[i+1])+mark.width/2<size/2.0,"marker inside gauge bounds");}
   check(d.extrema(Double.NaN,Double.NaN).isEmpty(),"no fabricated markers");
  }
 }
}''')
   files=['GaugeExtrema.java','VehicleReadings.java','PerformanceValues.java','TyrePressure.java','DisplayUnits.java','VoltageScale.java','ThemeStyle.java','VectorDial.java']
   subprocess.run(['javac','--release','8','-d',str(p),*[str(SRC/n) for n in files],str(h)],check=True)
   subprocess.run(['java','-Xverify:all','-cp',str(p),'moi3.performance.ExtremaProof'],check=True)
