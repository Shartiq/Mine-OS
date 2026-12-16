package pixelpc.client.apps.minestudio;

import java.io.*;
import java.nio.file.*;
import java.util.Arrays;

// Step = sixteenth note. Each nonzero cell holds the duration in steps.
final class Project {
    static final int TRACKS=8, STEPS=64, NOTES=36;
    static final int SIZE=8+TRACKS*(3+STEPS*NOTES);
    static final String[] SOUNDS={"Kick","Snare","Hi-hat","Clap","Piano","Bass","Synth","Pluck","Bell","Organ","Pad","Keys"};
    final int[] sound={0,1,2,3,4,5,6,7}, volume={85,70,45,60,80,75,65,70};
    final boolean[] mute=new boolean[TRACKS];
    final byte[][][] notes=new byte[TRACKS][STEPS][NOTES];
    int bpm=120, bars=1, solo=-1;
    boolean drum(int lane) { return lane<4; }
    boolean audible(int i) { return !mute[i] && (solo<0 || i==solo); }
    int start(int lane,int step,int pitch) {
        for (int i=step;i>=step/16*16;i--)
            if (notes[lane][i][pitch]>step-i) return i;
        return -1;
    }
    void put(int lane,int step,int pitch,int length) {
        int end=Math.min(step+length,step/16*16+16);
        for (int i=step/16*16;i<end;i++)
            if (i+notes[lane][i][pitch]>step) notes[lane][i][pitch]=0;
        notes[lane][step][pitch]=(byte)(end-step);
    }
    void clear(int lane,int bar) {
        for (int i=bar*16;i<bar*16+16;i++) Arrays.fill(notes[lane][i],(byte)0);
    }
    void copy(int from,int to) {
        for (int i=0;i<8;i++) for (int j=0;j<16;j++)
            notes[i][16*to+j]=notes[i][16*from+j].clone();
        bars=Math.max(bars,to+1);
    }
    void demo() {
        for (int i=0;i<16;i++) {
            if (i%4==0) put(0,i,0,1);
            if (i%8==4) put(1,i,0,1);
            if (i%2==0) put(2,i,0,1);
            if (i%4==0) put(5,i,new int[]{12,8,5,10}[i/4],3);
            if (i%2==0) put(4,i,new int[]{12,19,15,19,17,20,14,17}[i/2],2);
        }
    }
    byte[] pack() {
        var b=java.nio.ByteBuffer.allocate(SIZE);
        b.putInt(0x4d530001).putShort((short)bpm).put((byte)bars).put((byte)(solo+1));
        for (int i=0;i<TRACKS;i++) {
            b.put((byte)sound[i]).put((byte)volume[i]).put((byte)(mute[i]?1:0));
            for (var row:notes[i]) b.put(row);
        }
        return b.array();
    }
    static Project unpack(byte[] data) throws IOException {
        Project p=new Project();
        var b=java.nio.ByteBuffer.wrap(data);
        if (data.length!=SIZE || b.getInt()!=0x4d530001) throw new IOException();
        p.bpm=b.getShort(); p.bars=b.get(); p.solo=b.get()-1;
        if (p.bpm<60 || p.bpm>200 || p.bars<1 || p.bars>4 || p.solo< -1 || p.solo>7) throw new IOException();
        for (int i=0;i<TRACKS;i++) {
            int s=p.sound[i]=b.get(), v=p.volume[i]=b.get();
            int muted=b.get();
            if (muted!=0 && muted!=1) throw new IOException();
            p.mute[i]=muted==1;
            if (s<(i<4?0:4) || s>=(i<4?4:SOUNDS.length) || v<0 || v>100) throw new IOException();
            for (int j=0;j<STEPS;j++) {
                b.get(p.notes[i][j]);
                for (int k=0;k<NOTES;k++) {
                    int len=p.notes[i][j][k];
                    if (len<0 || len>16-j%16 || (i<4 && (len>1 || k>0 && len>0))) throw new IOException();
                }
            }
        }
        return p;
    }
    void save(Path file) throws IOException {
        Files.createDirectories(file.getParent());
        Path tmp=Files.createTempFile(file.getParent(),"studio",".tmp");
        try {
            Files.write(tmp,pack());
            Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
        } finally { Files.deleteIfExists(tmp); }
    }
}
