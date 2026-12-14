package pixelpc;

// Prices and payouts in hundredths of a MineCoin. No client-supplied prices.
public final class BankRules {
    private BankRules() {}
    public enum Product {
        midnight(350), gold(800);
        public final long price;
        Product(long price) { this.price=price; }
    }
    public enum Career {
        accountant(200), logistics(250), developer(300),
        courier(425), electrician(550), musician(400), archaeologist(475),
        mechanic(575), artist(500), sorter(375);
        public static final int TOP=10;
        public boolean interactive() { return ordinal()>developer.ordinal(); }
        private final long base;
        Career(long base) { this.base=base; }
        public int level(long completed) { return 1+(int)Math.min(TOP-1,completed/5); }
        public long pay(long completed) { return base+50L*(level(completed)-1); }
        public int first(int a,long count) { return a+10*(level(count)-1); }
        public int second(int b) { return this==logistics?2+b%8:b; }
        public String question(int a,int b,long count) {
            int x=first(a,count),y=second(b);
            return switch(this) {
                case accountant -> x+" + "+y+" = ?";
                case logistics -> x+" / "+y;
                case developer -> Integer.toString(100*x+y);
                default -> throw new IllegalStateException("Interactive shift");
            };
        }
        String answer(int a,int b,long count) {
            int x=first(a,count),y=second(b);
            return switch(this) {
                case accountant -> Integer.toString(x+y);
                case logistics -> Integer.toString((x+y-1)/y);
                case developer -> new StringBuilder(question(a,b,count)).reverse().toString();
                default -> throw new IllegalStateException("Interactive shift");
            };
        }
    }
    public static long nextLimit(long limit) { return limit==500?2000:limit==2000?10000:500; }
    public static long interest(long principal) { return principal/100; }
}
