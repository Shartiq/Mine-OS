package pixelpc.client.apps.dime;

import java.util.Locale;

final class DimeMoney {
    static long parse(String input) {
        return parse(input,8);
    }

    static long bet(String input) { return parse(input,16); }
    private static long parse(String input,int digits) {
        if (!input.matches("[0-9]{1,"+digits+"}([.,][0-9]{1,2})?")) return 0;
        String[] parts=input.split("[.,]");
        return Long.parseLong(parts[0])*100+(parts.length==1?0:Long.parseLong((parts[1]+"0").substring(0,2)));
    }

    static String format(long cents) {
        return String.format(Locale.ROOT,"%d.%02d Ɛ",cents/100,cents%100);
    }
}
