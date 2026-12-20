from pathlib import Path
import subprocess
import tempfile
import unittest

ROOT=Path(__file__).resolve().parents[1]
SOURCE=ROOT/'overlay/performance/src/moi3/performance/DialTileReadings.java'

class DialTileReadingsTest(unittest.TestCase):
    def test_saved_vehicle_contract_units_and_missing_data(self):
        code='''package moi3.performance;
import java.util.*;
public class DialTileProof {
 static void ok(boolean value){if(!value)throw new AssertionError();}
 static void put(Map<String,String> feed,String id,String unit,String raw){
  feed.put(id+".state","VALID");feed.put(id+".valid","true");feed.put(id+".supported","true");
  feed.put(id+".count","1");feed.put(id+".unit",unit);feed.put(id+".raw",raw);
 }
 public static void main(String[] args){
  Map<String,String> f=new HashMap<>();f.put("schema","1");f.put("origin","HMI");
  put(f,"sport.pressure","bar","2.4");put(f,"sport.power","kW","115");
  put(f,"accel.lateral","g","0.3");put(f,"accel.longitudinal","m/s^2","3.92266");
  put(f,"altitude","m","-12");put(f,"steeringWheelAngle","degree","-5.3");
  ok(DialTileReadings.read(f,7).text.equals("2.4"));ok(DialTileReadings.read(f,9).text.equals("115"));
  DialTileReadings powerHp=DialTileReadings.read(f,9,true,true);
  ok(powerHp.text.equals("154")&&powerHp.unit.equals("hp")&&
     powerHp.dialValue(9)==DialTileReadings.read(f,9).dialValue(9));
  ok(Math.abs(DialTileReadings.powerAxisMax(true)-402.3066)<0.001);
  f.put("pressure.preference","psi");ok(DialTileReadings.read(f,7).text.equals("34.8")&&DialTileReadings.read(f,7).unit.equals("psi"));
  ok(DialTileReadings.read(f,7).dialValue(7)==800);f.put("pressure.preference","bar");
  ok(Math.abs(DialTileReadings.read(f,8).value-0.5)<0.00001);
  ok(DialTileReadings.read(f,8).text.equals("0.50"));
  put(f,"accel.lateral","g","0.04");put(f,"accel.longitudinal","m/s^2","4.9");
  ok(Math.abs(DialTileReadings.read(f,8).value-Math.hypot(0.04,4.9/9.80665))<0.00001);ok(DialTileReadings.read(f,8).dialValue(8)>=500);
  put(f,"accel.lateral","g","0.04");put(f,"accel.longitudinal","m/s^2","0");ok(DialTileReadings.read(f,8).text.equals("0.04"));
  put(f,"accel.lateral","g","0");put(f,"accel.longitudinal","m/s^2","-7.84532");
  ok(Math.abs(DialTileReadings.read(f,8).value-0.8)<0.00001&&DialTileReadings.read(f,8).text.equals("0.80"));
  put(f,"accel.longitudinal","g","-0.8");ok(DialTileReadings.read(f,8).text.equals("0.80"));
  put(f,"accel.longitudinal","g","-0.235");ok(DialTileReadings.read(f,8).text.equals("0.24"));
  put(f,"accel.lateral","m/s^2","2.941995");put(f,"accel.longitudinal","m/s^2","3.92266");ok(DialTileReadings.read(f,8).text.equals("0.50"));
  put(f,"accel.lateral","percent","0.3");ok(!DialTileReadings.read(f,8).valid);
  put(f,"accel.lateral","g","0.3");put(f,"accel.longitudinal","m/s^2","3.92266");
  ok(DialTileReadings.read(f,10).text.equals("-12"));ok(DialTileReadings.read(f,11).valid);
  f.put("distance.preference","miles");ok(DialTileReadings.read(f,10).text.equals("-39")&&DialTileReadings.read(f,10).unit.equals("ft"));
  f.put("distance.preference","km");
  f.put("accel.longitudinal.state","STALE");ok(!DialTileReadings.read(f,8).valid);
  f.put("accel.longitudinal.state","LAST KNOWN");ok(DialTileReadings.read(f,8).valid);f.put("accel.longitudinal.state","VALID");
  f.put("sport.pressure.unit","percent");ok(!DialTileReadings.read(f,7).valid);
  f.put("origin","SIMULATOR");ok(!DialTileReadings.read(f,9).valid);
  ok(DialTileReadings.read(f,9,true,true).text.equals("--"));
 }
}'''
        with tempfile.TemporaryDirectory() as directory:
            harness=Path(directory)/'DialTileProof.java';harness.write_text(code)
            subprocess.run(['javac','--release','8','-sourcepath',str(SOURCE.parents[2]),'-d',directory,str(SOURCE),str(harness)],check=True)
            subprocess.run(['java','-cp',directory,'moi3.performance.DialTileProof'],check=True)
