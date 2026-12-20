package moi3.datamonitor;

import java.util.*;

/**
 * Visible-only, read-only RSI bindings for the energy, yaw, gear, parking and vehicle-status tile content
 * (live catalogue 2026-11-09). One subscription per demanded id, closed as soon as the id leaves the demand,
 * one initial read per new binding, no polling. Decoding is a pure function ({@link #decode}) so it is testable offline.
 *
 * Every id keeps the normal SignalBook contract: raw, unit, valid, supported, count, freshness. Structured elements
 * (parking sectors, lights, doors, climate) are flattened into one compact "key=value;key=value" raw string that
 * the tile side parses; an element the car does not answer is never turned into zero or "closed".
 * Windows are deliberately absent: RSI exposes only comfort-open control switches for windows, no position or state.
 */
final class RsiVehicleDecoder {
    enum Kind {SCALAR,SWITCH,SWITCH_MAP,PDC,CTA,CLIMATE}
    static final class Spec {
        final String id,name,service,collection,note;final Kind kind;final int limit;final String[] units;
        Spec(String id,Kind kind,String service,String collection,String name,int limit,String note,String... units){
            this.id=id;this.kind=kind;this.service=service;this.collection=collection;this.name=name;this.limit=limit;this.note=note;this.units=units;
        }
        boolean engineIndication(){return "propulsion".equals(service);}
        boolean consumptionIndication(){return id.startsWith("consumption.");}
        boolean currentIndication(){
            return engineIndication()||consumptionIndication()||"boardnet.voltage".equals(id)||"gear.current".equals(id)||"gear.recommended".equals(id);
        }
    }
    static final Spec[] SPECS={
        new Spec("rsi.engine.relativePressure",Kind.SCALAR,"propulsion","valueIndications","primaryEngineRelChargingAirPressureIndication",1,"relative charge-air pressure indication","percent"),
        new Spec("rsi.engine.maxPressure",Kind.SCALAR,"propulsion","valueIndications","primaryEngineMaxChargingAirPressureIndication",1,"maximum charge-air pressure indication","bar"),
        new Spec("rsi.engine.power",Kind.SCALAR,"propulsion","valueIndications","primaryEngineCurrentOutputPowerIndication",1,"current engine output power indication","kW"),
        new Spec("rsi.engine.absolutePressure",Kind.SCALAR,"propulsion","valueIndications","primaryEngineAbsChargingAirPressureIndication",1,"absolute charge-air pressure indication","bar"),
        new Spec("fuel",Kind.SCALAR,"energystorage","valueIndications","primaryEngineFuelLevelIndication",1,"fuel level","percent"),
        new Spec("soc",Kind.SCALAR,"energystorage","valueIndications","secondaryEngineBatteryStateOfChargeIndication",1,"HV battery state of charge","percent"),
        new Spec("boardnet.voltage",Kind.SCALAR,"energystorage","valueIndications","boardnetBatteryVoltageIndication",1,"12 V boardnet voltage","V"),
        // The same element answered with unit kW and with kWh_per_100km in the 2026-11-09 captures: the unit is carried, never assumed.
        new Spec("elec",Kind.SCALAR,"drivingstatistic","valueIndications","currentAverageSecondaryEngineConsumptionIndication",1,"electric power or average consumption (unit varies)","kW","kWh_per_100km"),
        new Spec("consumption.current.primary",Kind.SCALAR,"drivingstatistic","valueIndications","currentAveragePrimaryEngineConsumptionIndication",1,"current fuel consumption (RSI-reported unit)"),
        new Spec("consumption.short.primary",Kind.SCALAR,"drivingstatistic","valueIndications","shortTermAveragePrimaryEngineConsumptionIndication",1,"short-term average primary engine consumption"),
        new Spec("consumption.short.secondary",Kind.SCALAR,"drivingstatistic","valueIndications","shortTermAverageSecondaryEngineConsumptionIndication",1,"short-term average secondary engine consumption"),
        new Spec("consumption.long.primary",Kind.SCALAR,"drivingstatistic","valueIndications","longTermAveragePrimaryEngineConsumptionIndication",1,"long-term average primary engine consumption"),
        new Spec("consumption.long.secondary",Kind.SCALAR,"drivingstatistic","valueIndications","longTermAverageSecondaryEngineConsumptionIndication",1,"long-term average secondary engine consumption"),
        new Spec("yaw",Kind.SCALAR,"drivingstate","valueIndications","yawRateIndication",1,"yaw rate","degree/s"),
        new Spec("recuperation",Kind.SCALAR,"gearbox","valueIndications","recuperationLevelIndication",1,"HMIPath.recuperation_level: 0 no display, 1..5 levels"),
        new Spec("gear.current",Kind.SCALAR,"gearbox","valueIndications","currentGearIndication",1,"current gear"),
        new Spec("gear.recommended",Kind.SCALAR,"gearbox","valueIndications","recommendedGearIndication",1,"recommended gear"),
        new Spec("gear.mode",Kind.SWITCH,"gearbox","switchIndications","gearTransmissionModeIndication",1,"transmission mode"),
        new Spec("gear.reverse",Kind.SWITCH,"gearbox","switchIndications","reverseGearIndication",1,"reverse gear"),
        new Spec("pdc",Kind.PDC,"parking","pdcSectors",null,16,"parking distance sectors"),
        new Spec("cta",Kind.CTA,"parking","crossTrafficAlertSectors",null,4,"cross traffic alert sectors"),
        new Spec("lights",Kind.SWITCH_MAP,"lighting","switchIndications",null,24,"lights"),
        new Spec("doors",Kind.SWITCH_MAP,"door","switchIndications",null,16,"doors and lids"),
        new Spec("climate",Kind.CLIMATE,"hvac","valueIndications",null,60,"climate zone intensity")
    };
    static final String[] IDS;
    static {String[] ids=new String[SPECS.length];for(int i=0;i<ids.length;i++)ids[i]=SPECS[i].id;IDS=ids;}
    static Spec spec(String id){for(Spec s:SPECS)if(s.id.equals(id))return s;return null;}

    /** Result of decoding one resource answer. raw==null means the car delivered no usable value. */
    static final class Decoded {
        final Object raw;final String unit,flags;final boolean valid;
        Decoded(Object raw,String unit,boolean valid,String flags){this.raw=raw;this.unit=unit;this.valid=valid;this.flags=flags;}
    }

    // ---- pure decoding -------------------------------------------------------------------------------------------
    static Decoded decode(Spec spec,Iterable<? extends Map<String,Object>> rows,Object undefined){
        List<Map<String,Object>> list=new ArrayList<Map<String,Object>>();
        if(rows!=null)for(Map<String,Object> row:rows)if(row!=null)list.add(row);
        switch(spec.kind){
            case SCALAR:return scalar(spec,list,undefined);
            case SWITCH:return single(spec,list,undefined);
            case PDC:return pdc(list,undefined);
            case CTA:return cta(list,undefined);
            case CLIMATE:return climate(list,undefined);
            default:return switchMap(spec,list,undefined);
        }
    }
    private static Map<String,Object> byName(List<Map<String,Object>> rows,String name){
        for(Map<String,Object> row:rows)if(name.equals(row.get("name")))return row;
        return null;
    }
    /** Null when the element carries no special state; otherwise the state text (UNDEFINED means "none"). */
    private static String special(Map<String,Object> row,Object undefined){
        Object state=row.get("specialState");
        if(state==null||state==undefined)return null;
        String text=state.toString();return text.isEmpty()?null:text;
    }
    private static String text(Object value,Object undefined){return value==null||value==undefined?null:value.toString();}
    private static String unitOf(Map<String,Object> row){
        for(Map.Entry<String,Object> entry:row.entrySet())if(entry.getKey().startsWith("unit")&&entry.getValue() instanceof String)return (String)entry.getValue();
        return "";
    }
    static Decoded scalar(Spec spec,List<Map<String,Object>> rows,Object undefined){
        Map<String,Object> row=byName(rows,spec.name);
        if(row==null)return new Decoded(null,"?",false,"RSI "+spec.service+": element not returned");
        String state=special(row,undefined);
        String unit=spec.consumptionIndication()?text(row.get("unitConsumption"),undefined):unitOf(row);
        if(unit==null)unit="";
        Object raw=row.get("currentValue");
        String flags="RSI "+spec.service+"/"+spec.name+" specialState="+state;
        boolean valid=raw instanceof Number&&Double.isFinite(((Number)raw).doubleValue());
        if(!valid)return new Decoded(raw==undefined?null:raw,unit.isEmpty()?"?":unit,false,flags+"; no numeric value");
        if(state!=null&&!(spec.id.equals("fuel")&&state.equals("noFuelLevelWarning"))&&!((spec.engineIndication()||spec.consumptionIndication())&&state.equals("normal")))
            return new Decoded(raw,unit.isEmpty()?"?":unit,false,flags+"; special state, value not a reading");
        if(spec.engineIndication()||spec.consumptionIndication()||"gear.recommended".equals(spec.id)){
            Object reason=row.get("restrictionReason");
            String restriction=text(reason,undefined);
            if(spec.consumptionIndication()&&reason instanceof Map){
                Object name=((Map<?,?>)reason).get("name");
                if(name instanceof String)restriction=(String)name;
            }
            if(restriction!=null&&!restriction.isEmpty()&&!"none".equals(restriction)&&
               !(spec.consumptionIndication()&&"NORMAL".equals(restriction)))
                return new Decoded(raw,unit.isEmpty()?"?":unit,false,flags+"; restrictionReason="+restriction);
        }
        if(spec.consumptionIndication()&&unit.isEmpty())return new Decoded(raw,"?",false,flags+"; no consumption unit");
        if(spec.units.length>0&&!Arrays.asList(spec.units).contains(unit))return new Decoded(raw,unit.isEmpty()?"?":unit,false,flags+"; unexpected unit '"+unit+"'");
        double n=((Number)raw).doubleValue();
        if(spec.id.equals("recuperation")&&(n<0||n>5||n!=Math.rint(n)))return new Decoded(raw,"-",false,flags+"; reserved or invalid level");
        Object min=row.get("minValue"),max=row.get("maxValue");
        if(min instanceof Number&&n<((Number)min).doubleValue()||max instanceof Number&&n>((Number)max).doubleValue())
            return new Decoded(raw,unit.isEmpty()?"?":unit,false,flags+"; outside declared range");
        return new Decoded(raw,unit.isEmpty()?"-":unit,true,flags);
    }
    static Decoded single(Spec spec,List<Map<String,Object>> rows,Object undefined){
        Map<String,Object> row=byName(rows,spec.name);
        if(row==null)return new Decoded(null,"?",false,"RSI "+spec.service+": element not returned");
        String value=text(row.get("switchValue"),undefined),state=special(row,undefined);
        String flags="RSI "+spec.service+"/"+spec.name+" specialState="+state;
        if(value==null)return new Decoded(null,"-",false,flags+"; no switch value");
        return new Decoded(value,"-",state==null,flags);
    }
    /** name=switchValue pairs, "Indication" and the door/light prefixes stripped; unknown values stay verbatim. */
    static Decoded switchMap(Spec spec,List<Map<String,Object>> rows,Object undefined){
        StringBuilder out=new StringBuilder();int count=0;
        for(Map<String,Object> row:rows){
            Object name=row.get("name");String value=text(row.get("switchValue"),undefined);
            if(!(name instanceof String)||value==null||special(row,undefined)!=null)continue;
            if(out.length()>0)out.append(';');
            out.append(shortName((String)name)).append('=').append(value);count++;
        }
        String flags="RSI "+spec.service+"/"+spec.collection+" entries="+count;
        return count==0?new Decoded(null,"-",false,flags+"; none usable"):new Decoded(out.toString(),"-",true,flags);
    }
    static String shortName(String name){
        String s=name.endsWith("StateIndication")?name.substring(0,name.length()-15):name.endsWith("Indication")?name.substring(0,name.length()-10):name;
        return s.startsWith("door")&&s.length()>4?s.substring(4):s;
    }
    /** name=spacingCm,warningLevel,state per sector; spacing empty when the sector reports none (not zero). */
    static Decoded pdc(List<Map<String,Object>> rows,Object undefined){
        TreeMap<String,String> sectors=new TreeMap<String,String>();
        for(Map<String,Object> row:rows){
            Object name=row.get("name");if(!(name instanceof String))continue;
            Object spacing=row.get("spacing");
            String cm=spacing instanceof Number&&Double.isFinite(((Number)spacing).doubleValue())?trim(((Number)spacing).doubleValue()):"";
            sectors.put((String)name,cm+","+text(row.get("warningLevel"),undefined)+","+text(row.get("state"),undefined));
        }
        return join("RSI parking/pdcSectors",sectors);
    }
    /** location=spacing,warningLevel,sensorState; spacing may be a word such as noObstacle (kept verbatim, never a number). */
    static Decoded cta(List<Map<String,Object>> rows,Object undefined){
        TreeMap<String,String> sectors=new TreeMap<String,String>();
        for(Map<String,Object> row:rows){
            Object location=row.get("location");if(!(location instanceof String))continue;
            sectors.put((String)location,text(row.get("spacing"),undefined)+","+text(row.get("warningLevel"),undefined)+","+text(row.get("sensorState"),undefined));
        }
        return join("RSI parking/crossTrafficAlertSectors",sectors);
    }
    private static Decoded join(String flags,TreeMap<String,String> sectors){
        if(sectors.isEmpty())return new Decoded(null,"-",false,flags+": none returned");
        StringBuilder out=new StringBuilder();
        for(Map.Entry<String,String> e:sectors.entrySet()){if(out.length()>0)out.append(';');out.append(e.getKey()).append('=').append(e.getValue());}
        return new Decoded(out.toString(),"cm",true,flags+" sectors="+sectors.size());
    }
    /** zone=percent for the climatisation intensity rows only. */
    static Decoded climate(List<Map<String,Object>> rows,Object undefined){
        StringBuilder out=new StringBuilder();int count=0;
        for(Map<String,Object> row:rows){
            Object name=row.get("name"),value=row.get("currentValue");
            if(!(name instanceof String)||!((String)name).endsWith("ClimatisationStateIntensityValueIndicationObject"))continue;
            if(!(value instanceof Number)||!Double.isFinite(((Number)value).doubleValue())||special(row,undefined)!=null||!"percent".equals(unitOf(row)))continue;
            String zone=((String)name).replace("ClimatisationStateIntensityValueIndicationObject","").replace("ClimatisationZone","");
            if(out.length()>0)out.append(';');
            out.append(zone).append('=').append(trim(((Number)value).doubleValue()));count++;
        }
        String flags="RSI hvac/valueIndications zones="+count;
        return count==0?new Decoded(null,"percent",false,flags+"; none usable"):new Decoded(out.toString(),"percent",true,flags);
    }
    private static String trim(double v){return v==Math.rint(v)?Long.toString((long)v):Double.toString(v);}
}
