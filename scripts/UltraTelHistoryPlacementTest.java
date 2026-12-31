import org.telegram.messenger.UltraTelHistoryPlacement;

public final class UltraTelHistoryPlacementTest {
    private static void eq(int expected,int observed) {
        if(expected!=observed)throw new AssertionError("expected "+expected+", got "+observed);
    }
    public static void main(String[] args) {
        int d=1800000000;
        int[] ids={10,8},dates={d,d}; long[] groups={0,0};
        eq(1, UltraTelHistoryPlacement.anchor(ids,dates,groups,9,d,true,true));
        eq(-1, UltraTelHistoryPlacement.anchor(ids,dates,groups,10,d,true,true));
        eq(-1, UltraTelHistoryPlacement.anchor(ids,dates,groups,11,d,false,true));
        eq(-1, UltraTelHistoryPlacement.anchor(ids,dates,groups,7,d,true,false));
        eq(0, UltraTelHistoryPlacement.anchor(ids,dates,groups,11,d,true,true));
        eq(2, UltraTelHistoryPlacement.anchor(ids,dates,groups,7,d,true,true));
        eq(0, UltraTelHistoryPlacement.anchor(ids,dates,new long[]{4,4},9,d,true,true));
        eq(1, UltraTelHistoryPlacement.anchor(new int[]{10,0,8},new int[]{d,0,d-86400},new long[3],9,d,true,true));
        eq(2, UltraTelHistoryPlacement.anchor(new int[]{10,0,8},new int[]{d,0,d-86400},new long[3],9,d-86400,true,true));
        eq(0, UltraTelHistoryPlacement.anchor(new int[0],new int[0],new long[0],9,d,true,true));
        eq(-1, UltraTelHistoryPlacement.anchor(new int[0],new int[0],new long[0],9,d,false,true));
        eq(-1, UltraTelHistoryPlacement.anchor(ids,dates,groups,9,0,true,true));
        System.out.println("UltraTel placement tests OK: 12 cases");
    }
}