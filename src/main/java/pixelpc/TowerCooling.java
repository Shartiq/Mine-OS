package pixelpc;

import java.util.Arrays;

/** Virtual components. One server step per second, temperatures in degrees Celsius. */
public final class TowerCooling {
    public static final int THROTTLE=85, TRIP=100, RESTART=60;
    private static final int[] CAPACITY={0,21,25,28,32,35};
    private static final int[] RPM={0,1400,1550,1700,1900,2100};
    private final int[] temp={32,32,30,29};
    private int cpuSetting,caseSetting;
    private long last=-1;
    public static final int SERVICE_DUE=70;
    private static final int DUST_LIMIT=72000, PASTE_LIMIT=144000;
    private long wearTime=-1;
    private int dustTicks,pasteTicks;
    private boolean locked;
    boolean post;
    int peak() { return Math.max(temp[0],temp[1]); }
    boolean locked() { return locked; }

    public record Load(int cpu,int gpu,int ram,int disk) {
        static final Load IDLE=new Load(3,2,5,0), FULL=new Load(100,100,100,100);
        Load max(Load b) {
            return new Load(Math.max(cpu,b.cpu),Math.max(gpu,b.gpu),Math.max(ram,b.ram),Math.max(disk,b.disk));
        }
        public String wire() { return cpu+" "+gpu+" "+ram+" "+disk; }
        static Load read(String value) {
            if (value.length()>15) throw new IllegalArgumentException();
            int[] a=parse(value,4);
            for (int n:a) if (n<0 || n>100) throw new IllegalArgumentException();
            return new Load(a[0],a[1],a[2],a[3]);
        }
    }
    private static int[] parse(String value,int length) {
        String[] parts=value.split(" ",-1);
        if (parts.length!=length) throw new IllegalArgumentException();
        return Arrays.stream(parts).mapToInt(Integer::parseInt).toArray();
    }
    private static boolean valid(int setting) { return setting>=0 && setting<=100 && setting%25==0; }
    boolean configure(boolean cpu,int value) {
        if (!valid(value)) return false;
        if (cpu) cpuSetting=value; else caseSetting=value;
        return true;
    }
    static int fan(int bits,int n) {
        int id=(bits>>>(3*n))&7;
        return id<CAPACITY.length?id:0;
    }
    private static final int[] DEFAULTS={30,70,100,30,70,100,0,0};
    private final int[] tuning=DEFAULTS.clone();
    boolean tune(String command) {
        if (command.equals("reset")) {
            System.arraycopy(DEFAULTS,0,tuning,0,8);
            configure(true,0);
            configure(false,0);
            return true;
        }
        if (!command.matches("p[0-7][+-]")) return false;
        int i=command.charAt(1)-'0';
        int step=command.endsWith("+")?5:-5;
        int low=i>=6?0:i%3==0?20:tuning[i-1];
        int high=i>=6?30:i%3==2?100:tuning[i+1];
        tuning[i]=Math.clamp(tuning[i]+step,low,high);
        if (i<6) configure(i<3,0);
        return true;
    }
    private String settings() {
        return java.util.Arrays.stream(tuning).mapToObj(Integer::toString).collect(java.util.stream.Collectors.joining(" "));
    }
    int duty(boolean cpu) {
        int manual=cpu?cpuSetting:caseSetting;
        if (manual!=0) return manual;
        int t=cpu?temp[0]:peak(), i=cpu?0:3;
        if (t<=40) return tuning[i];
        if (t>=75) return tuning[i+2];
        if (t<=60) return tuning[i]+(t-40)*(tuning[i+1]-tuning[i])/20;
        return tuning[i+1]+(t-60)*(tuning[i+2]-tuning[i+1])/15;
    }
    public static int rpm(int id,int duty) {
        return id>0 && id<RPM.length?RPM[id]*duty/100:0;
    }
    // RMS emphasizes a fast CPU cooler without drowning out the case fans.
    static float soundSpeed(int mask,int cpuDuty,int caseDuty) {
        int count=0,sum=0;
        for (int i=0;i<=Fan.CPU;i++) {
            int speed=rpm(fan(mask,i),i==Fan.CPU?cpuDuty:caseDuty);
            if (speed==0) continue;
            sum+=speed*speed;
            count++;
        }
        return count==0?0f:(float)Math.sqrt((double)sum/count)/2100f;
    }
    // A powered tower can sleep between samples when nobody is watching.
    void updateWear(long now) {
        if (wearTime>=0 && now>wearTime) {
            int elapsed=(int)Math.min(PASTE_LIMIT,now-wearTime);
            dustTicks=Math.min(DUST_LIMIT,dustTicks+elapsed);
            pasteTicks=Math.min(PASTE_LIMIT,pasteTicks+elapsed);
        }
        wearTime=now;
    }
    void power(boolean on,long now) {
        if (on) wearTime=now;
        else {
            updateWear(now);
            wearTime=-1;
        }
    }
    boolean service(String action,long now) {
        if (!action.equals("clean") && !action.equals("repaste")) return false;
        if (wearTime>=0) updateWear(now);
        if (action.equals("clean")) dustTicks=0;
        else pasteTicks=0;
        return true;
    }
    int dustStage() { return dust()>=SERVICE_DUE?3:dust()>=40?2:dust()>=15?1:0; }
    private int dust() { return dustTicks*100/DUST_LIMIT; }
    private int pasteWear() { return pasteTicks*100/PASTE_LIMIT; }
    public static int efficiency(int wear) { return 100-wear*40/100; }
    private void move(int i,int target,int rate) {
        int delta=target-temp[i];
        temp[i]+=Integer.signum(delta)*Math.min(rate,Math.ceilDiv(Math.abs(delta),6));
        temp[i]=Math.min(TRIP,temp[i]);
    }
    // Off-time is applied lazily, including across chunk reloads.
    void cool(long now) {
        if (last<0 || now<last) last=now;
        int seconds=(int)Math.min(60,(now-last)/20);
        if (seconds>0) {
            for (int i=0;i<4;i++) temp[i]=Math.max(28,temp[i]-seconds*3);
            last=now;
        }
        if (peak()<=RESTART) locked=false;
    }
    void sample(PcSpecs pc,int fans,Load load,long now) {
        sample(pc,fans,load,now,false);
    }
    void sample(PcSpecs pc,int fans,Load load,long now,boolean dry) {
        sample(pc,fans,load,now,dry?0:100);
    }
    void sample(PcSpecs pc,int fans,Load load,long now,int coverage) {
        sample(pc,fans,load,now,coverage,2,0);
    }
    // Matched flow moves heat across the case. Excess flow still vents through
    // passive openings. Reversed mounts lose some efficiency to recirculation.
    static int airflow(int fans,int chassis,int reversed) {
        int in=0,out=0,wrong=0;
        for (int i=0;i<Fan.count(chassis);i++) {
            int capacity=CAPACITY[fan(fans,i)];
            if (Fan.intake(chassis,i,reversed)) in+=capacity;
            else out+=capacity;
            if ((reversed&(1<<i))!=0) wrong+=capacity;
        }
        int total=in+out;
        int excess=Math.max(0,Math.abs(in-out)-total/4);
        return total-excess*3/5-wrong/5;
    }
    void sample(PcSpecs pc,int fans,Load load,long now,int coverage,int chassis,int reversed) {
        sample(pc,fans,load,now,coverage,chassis,reversed,0);
    }
    void sample(PcSpecs pc,int fans,Load load,long now,int coverage,int chassis,int reversed,int cables) {
        if (locked || (last>=0 && now>=last && now-last<20)) return;
        last=now;
        updateWear(now);
        int cooler=CAPACITY[fan(fans,Fan.CPU)], flow=airflow(fans,chassis,reversed);
        int air=(Math.min(30,flow*duty(false)/450)*efficiency(dust())+50)/100;
        air=air*(100-Cables.obstruction(cables))/100;
        int sink=cooler==0?-20:cooler*duty(true)*efficiency(pasteWear())/10000;
        int heat=load.cpu*(60+pc.cpu()*10+tuning[6])/100+load.gpu/10;
        int target=37+heat-sink-air;
        if (coverage<100 && cooler>0) {
            // Poor contact limits both the heatsink and the benefit of case airflow.
            int dryTarget=43+heat-cooler*duty(true)/400-air/2;
            // Thermal throttling sheds most excess heat. Severe overload can still trip.
            if (dryTarget>THROTTLE) dryTarget=THROTTLE+(dryTarget-THROTTLE)/4;
            target+=(Math.max(target+3,dryTarget)-target)*(100-coverage)/100;
        }
        move(0,Math.max(33,target),coverage==0?7:5);
        move(1,Math.max(32,34+load.gpu*(48+pc.gpu()+tuning[7])/100+load.cpu/12-air),4);
        move(2,Math.max(30,32+load.ram/4+peak()/7-air/2),2);
        move(3,pc.disk()==null?28:Math.max(29,32+load.disk/4+peak()/9-air/2),2);
        locked=peak()>=TRIP;
    }
    String save() {
        return temp[0]+" "+temp[1]+" "+temp[2]+" "+temp[3]+" "+cpuSetting+" "+caseSetting+" "+last+" "+(locked?1:0)+" "+settings()
            +" "+dustTicks+" "+pasteTicks+" "+wearTime;
    }
    void restore(String saved) {
        if (saved.isEmpty()) return;
        String[] parts=saved.split(" ");
        if (parts.length!=8 && parts.length!=16 && parts.length!=19) return;
        try {
            long time=Long.parseLong(parts[6]);
            int[] a=parse(String.join(" ",Arrays.copyOf(parts,6)),6);
            for (int i=0;i<4;i++) temp[i]=Math.clamp(a[i],28,TRIP);
            cpuSetting=valid(a[4])?a[4]:0;
            caseSetting=valid(a[5])?a[5]:0;
            if (parts.length>=16) {
                int[] stored=parse(String.join(" ",Arrays.copyOfRange(parts,8,16)),8);
                for (int i=0;i<8;i++) tuning[i]=Math.clamp(stored[i],i>=6?0:i%3==0?20:tuning[i-1],i>=6?30:100);
            }
            if (parts.length==19) {
                dustTicks=Math.clamp(Integer.parseInt(parts[16]),0,DUST_LIMIT);
                pasteTicks=Math.clamp(Integer.parseInt(parts[17]),0,PASTE_LIMIT);
                wearTime=Long.parseLong(parts[18]);
            }
            last=time;
            locked=peak()>=TRIP || peak()>RESTART && parts[7].equals("1");
        } catch (NumberFormatException ignored) {}
    }
    public record Status(int cpu,int gpu,int ram,int disk,int cpuSetting,int caseSetting,
                         int cpuDuty,int caseDuty,int fans,int seconds,int[] tuning,int dust,int pasteWear) {
        public boolean missingPaste() { return pasteWear<0; }
        public boolean needsService() { return missingPaste() || dust>=SERVICE_DUE || pasteWear>=SERVICE_DUE; }
        public int peak() { return Math.max(cpu,gpu); }
        public int model(int i) { return fan(fans,i); }
        public static Status read(String wire) {
            int[] a=parse(wire,20);
            return new Status(a[0],a[1],a[2],a[3],a[4],a[5],a[6],a[7],a[8],a[9],Arrays.copyOfRange(a,10,18),a[18],a[19]);
        }
    }
    String wire(int fans,int seconds) { return wire(fans,seconds,false); }
    String wire(int fans,int seconds,boolean dry) {
        return temp[0]+" "+temp[1]+" "+temp[2]+" "+temp[3]+" "+cpuSetting+" "+caseSetting+" "
            +duty(true)+" "+duty(false)+" "+fans+" "+seconds+" "+settings()+" "+dust()+" "+(dry?-1:pasteWear());
    }
}
