package com.omiyaplus.railx.platform.door;

import net.minecraft.nbt.CompoundTag;

/** Model names are either shipped ids or SHA-256 blobs; never filesystem paths. */
public record DoorConfig(double spacing,double lateral,double height,double margin,double shift,
                         boolean reverse,double flashHz,String endModel,String middleModel,
                         String openSound,String closeSound,int count) {
    /** Zero preserves automatic spacing in existing saves. A fixed count includes both end doors. */
    public DoorConfig(double spacing,double lateral,double height,double margin,double shift,
                      boolean reverse,double flashHz,String endModel,String middleModel,String openSound,String closeSound){
        this(spacing,lateral,height,margin,shift,reverse,flashHz,endModel,middleModel,openSound,closeSound,0);
    }
    public static final String SS43_END="builtin:ss43_end", SS43_END2="builtin:ss43_end2", SS43_MIDDLE="builtin:ss43_middle";
    public static final DoorConfig DEFAULT = new DoorConfig(5,.72,0,2.5,0,false,2,
        SS43_END,SS43_MIDDLE,"","");
    static boolean pairedEnd(String id){return SS43_END.equals(id)||SS43_END2.equals(id);}
    public DoorConfig {
        range(spacing,.5,16); range(lateral,-.95,.95); range(height,-.02,2);
        range(margin,0,16); range(shift,-16,16); range(flashHz,.5,5);
        if(count!=0&&(count<2||count>256))throw new IllegalArgumentException("站台门数量需为 2 ~ 256");
        asset(endModel,false); asset(middleModel,false); asset(openSound,true); asset(closeSound,true);
    }
    public static void range(double value,double min,double max) {
        if(!Double.isFinite(value)||value<min||value>max)throw new IllegalArgumentException("参数超出范围: "+min+" ~ "+max);
    }
    public static void asset(String id,boolean sound) {
        if(!(sound&&id.isEmpty())&&!id.matches("[a-f0-9]{64}")&&
            !( !sound&&(id.equals("builtin:end")||id.equals("builtin:middle")||pairedEnd(id)||SS43_MIDDLE.equals(id))))
            throw new IllegalArgumentException("无效的资源编号");
    }
    public CompoundTag save() {
        var t=new CompoundTag();t.putDouble("Spacing",spacing);t.putDouble("Lateral",lateral);
        t.putDouble("Height",height);t.putDouble("Margin",margin);t.putDouble("Shift",shift);
        t.putBoolean("Reverse",reverse);t.putDouble("FlashHz",flashHz);
        t.putString("End",endModel);t.putString("Middle",middleModel);
        t.putString("OpenSound",openSound);t.putString("CloseSound",closeSound);t.putInt("Count",count);return t;
    }
    public static DoorConfig load(CompoundTag t) {
        return new DoorConfig(t.getDouble("Spacing"),t.getDouble("Lateral"),t.getDouble("Height"),
            t.getDouble("Margin"),t.getDouble("Shift"),t.getBoolean("Reverse"),t.getDouble("FlashHz"),
            t.getString("End"),t.getString("Middle"),t.getString("OpenSound"),t.getString("CloseSound"),t.getInt("Count"));
    }
}

