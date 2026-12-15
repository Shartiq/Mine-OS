package pixelpc;

import java.security.SecureRandom;

public final class Blackjack {
    private Blackjack() {}
    private static final SecureRandom RANDOM=new SecureRandom();
    static final String CARDS="ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";
    private static final String[] RANKS={"A","2","3","4","5","6","7","8","9","10","J","Q","K"};

    public static int suit(char card) { return CARDS.indexOf(card)/13; }
    public static String rank(char card) { return RANKS[CARDS.indexOf(card)%13]; }

    public static int score(String cards) {
        int sum=0;
        boolean ace=false;
        for (int i=0;i<cards.length();i++) {
            int value=CARDS.indexOf(cards.charAt(i))%13+1;
            sum+=Math.min(10,value);
            if (value==1) ace=true;
        }
        return ace && sum<=11?sum+10:sum;
    }

    static String shuffle() {
        char[] deck=CARDS.toCharArray();
        for (int i=51;i>0;i--) {
            int j=RANDOM.nextInt(i+1);
            char temp=deck[i];
            deck[i]=deck[j];
            deck[j]=temp;
        }
        return new String(deck);
    }

    static record Hand(long stake,String player,String dealer,String deck,String outcome) {
        static Hand deal(long stake,String deck) {
            String p=""+deck.charAt(0)+deck.charAt(2);
            String d=""+deck.charAt(1)+deck.charAt(3);
            boolean natural=score(p)==21;
            String result=score(d)==21?(natural?"push":"loss"):natural?"natural":"turn";
            return new Hand(stake,p,d,deck.substring(4),result);
        }

        String save() { return stake+" "+player+" "+dealer+" "+deck; }
        static Hand load(String saved) {
            String[] p=saved.split(" ");
            return new Hand(Long.parseLong(p[0]),p[1],p[2],p[3],"turn");
        }

        Hand play(String action) {
            if (!outcome.equals("turn")) throw new IllegalStateException();
            boolean twice=action.equals("double");
            if (twice && player.length()!=2) throw new IllegalArgumentException();
            String p=player,d=dealer;
            int used=0;
            if (action.equals("hit") || twice) {
                p+=deck.charAt(used++);
                if (!twice && score(p)<21) return new Hand(stake,p,d,deck.substring(used),"turn");
            } else if (!action.equals("stand")) throw new IllegalArgumentException();
            int total=score(p);
            if (total<=21) while (score(d)<17) d+=deck.charAt(used++);
            int house=score(d);
            String result=total>21?"loss":house>21 || total>house?"win":total==house?"push":"loss";
            return new Hand(twice?stake*2:stake,p,d,deck.substring(used),result);
        }

        long payout() {
            return switch (outcome) {
                case "natural" -> stake*2+stake/2;
                case "win" -> stake*2;
                case "push" -> stake;
                case "loss" -> 0;
                default -> throw new IllegalStateException();
            };
        }
    }
}
