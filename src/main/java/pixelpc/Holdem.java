package pixelpc;

import java.security.SecureRandom;
import java.util.*;
import java.util.random.RandomGenerator;

/** Four-seat, no-limit practice tournament. Only the world worker mutates a table. */
final class Holdem {
    static final int N=4, BIG=10, UNIT=1<<20;
    final int[] stack=new int[N], paid=new int[N], bet=new int[N], acted=new int[N],
        award=new int[N], move=new int[N], deck=new int[52];
    final boolean[] folded=new boolean[N], seated=new boolean[N];
    final int[][] hole=new int[N][2];
    final int[] board=new int[5];
    final RandomGenerator random;
    int hand, dealer=-1, actor, shown, price, increment, pot;
    boolean done, showdown;
    long revision;
    final List<PokerHistory.Action> actions=new ArrayList<>();
    private boolean recorded;
    private void log(int seat,int kind,int amount) {
        actions.add(new PokerHistory.Action(shown,seat,kind,amount));
    }
    int category(int i) {
        int value=strength(i);
        return value==8*UNIT+14?9:value/UNIT;
    }

    Holdem(RandomGenerator random) {
        this.random=random;
        revision=random.nextLong()>>>2;
        start();
    }

    // Rank 2..14, suit 0..3. Five tie-break digits follow the category.
    private static int straight(int mask) {
        if ((mask & (1<<14))!=0) mask|=2;
        for (int high=14;high>=5;high--) if (((mask>>(high-4))&31)==31) return high;
        return 0;
    }
    private static int best(int mask,int count) {
        int value=0;
        for (int r=14;r>=2 && count>0;r--) if ((mask&(1<<r))!=0) {
            value=value*16+r;
            count--;
        }
        return value;
    }
    static int score(int... cards) {
        int[] freq=new int[15], suit=new int[4];
        int mask=0,flush=0;
        for (int card:cards) {
            int r=2+card%13;
            freq[r]++;
            mask|=1<<r;
            suit[card/13]|=1<<r;
        }
        for (int s:suit) if (Integer.bitCount(s)>=5) {
            flush=s;
            int high=straight(s);
            if (high>0) return 8*UNIT+high;
        }
        int trips=0,pair=0,second=0;
        for (int r=14;r>=2;r--) {
            if (freq[r]==4) return 7*UNIT+r*16+best(mask^(1<<r),1);
            if (freq[r]==3 && trips==0) trips=r;
            else if (freq[r]>=2) {
                if (pair==0) pair=r;
                else if (second==0) second=r;
            }
        }
        if (trips>0 && pair>0) return 6*UNIT+trips*16+pair;
        if (flush!=0) return 5*UNIT+best(flush,5);
        int high=straight(mask);
        if (high>0) return 4*UNIT+high;
        if (trips>0) return 3*UNIT+trips*256+best(mask^(1<<trips),2);
        if (second>0) return 2*UNIT+pair*256+second*16+best(mask^(1<<pair)^(1<<second),1);
        if (pair>0) return UNIT+pair*4096+best(mask^(1<<pair),3);
        return best(mask,5);
    }
    int strength(int i) {
        int[] cards=Arrays.copyOf(board,shown+2);
        cards[shown]=hole[i][0];
        cards[shown+1]=hole[i][1];
        return score(cards);
    }
    int live() {
        int n=0;
        for (boolean f:folded) if (!f) n++;
        return n;
    }
    int next(int i) {
        do { i=(i+1)%N; } while (folded[i]);
        return i;
    }
    void start() {
        if (stack[0]==0 || stack[0]==4000) {
            Arrays.fill(stack,1000);
            dealer=-1;
        }
        hand++;
        actions.clear();
        recorded=false;
        done=showdown=false;
        bluffs=shown=pot=0;
        price=increment=BIG;
        for (int i=0;i<52;i++) deck[i]=i;
        for (int i=51;i>0;i--) {
            int j=random.nextInt(i+1),v=deck[i];
            deck[i]=deck[j]; deck[j]=v;
        }
        for (int i=0;i<N;i++) {
            seated[i]=stack[i]>0;
            folded[i]=!seated[i];
            move[i]=award[i]=paid[i]=bet[i]=0;
            acted[i]=-1;
        }
        dealer=next(dealer);
        int cursor=0;
        for (int k=0;k<2;k++) {
            int pos=dealer;
            do { pos=next(pos); hole[pos][k]=deck[cursor++]; } while (pos!=dealer);
        }
        for (int i=0;i<5;i++) {
            if (i==0 || i>=3) cursor++; // burn
            board[i]=deck[cursor++];
        }
        int small=live()==2?dealer:next(dealer), big=next(small);
        pay(small,5); pay(big,BIG);
        move[small]=6; move[big]=7;
        log(small,6,bet[small]);
        log(big,7,bet[big]);
        seek(big);
    }
    void pay(int i,int amount) {
        int n=Math.min(amount,stack[i]);
        stack[i]-=n; bet[i]+=n; paid[i]+=n; pot+=n;
    }
    int limit(int i) { return bet[i]+stack[i]; }
    boolean opponent(int i) {
        for (int j=0;j<N;j++) if (j!=i && !folded[j] && stack[j]>0) return true;
        return false;
    }
    int minRaise(int i) {
        if (limit(i)<=price || !opponent(i) || acted[i]>=0 && price-acted[i]<increment) return 0;
        return Math.min(limit(i),price+increment);
    }
    void seek(int after) {
        actor=-1;
        if (live()==1) { finish(); return; }
        for (int k=1;k<=N;k++) {
            int i=(after+k)%N;
            if (folded[i] || stack[i]==0) continue;
            if (!opponent(i)) {
                price=0;
                for (int j=0;j<N;j++) if (j!=i && !folded[j]) price=Math.max(price,bet[j]);
                if (bet[i]>=price) continue;
            }
            if (acted[i]<0 || bet[i]<price) { actor=i; return; }
        }
        returnExcess();
    }
    private void returnExcess() {
        // The last unmatched portion never enters a side pot or counts as a win.
        int leader=0,second=0;
        for (int i=1;i<N;i++) {
            if (paid[i]>paid[leader]) { second=paid[leader]; leader=i; }
            else second=Math.max(second,paid[i]);
        }
        int excess=paid[leader]-second;
        if (excess<=0) return;
        log(leader,8,excess);
        stack[leader]+=excess;
        paid[leader]-=excess;
        bet[leader]=Math.max(0,bet[leader]-excess);
        pot-=excess;
    }
    // -1 folds, 0 checks/calls, positive amounts are street totals.
    boolean act(int amount) {
        if (done || actor<0 || amount< -1) return false;
        int i=actor,before=stack[i];
        if (amount==-1) { folded[i]=true; move[i]=1; }
        else if (amount==0) {
            move[i]=price>bet[i]?3:2;
            pay(i,price-bet[i]);
        } else {
            int min=minRaise(i);
            if (min==0 || amount<min || amount>limit(i)) return false;
            increment=Math.max(increment,amount-price);
            price=amount;
            pay(i,price-bet[i]);
            move[i]=4;
        }
        if (stack[i]==0) move[i]=5;
        log(i,move[i]==5 && amount>0?9:move[i],before-stack[i]);
        acted[i]=price;
        seek(i);
        return true;
    }
    void advance() {
        if (done || actor>=0) return;
        if (shown==5) { finish(); return; }
        shown=shown==0?3:shown+1;
        price=0; increment=BIG;
        Arrays.fill(acted,-1);
        Arrays.fill(bet,0);
        for (int i=0;i<N;i++) if (!folded[i] && stack[i]>0) move[i]=0;
        seek(dealer);
    }
    void finish() {
        returnExcess();
        done=true; actor=-1;
        showdown=live()>1;
        int[] rank=new int[N];
        for (int i=0;i<N;i++) if (!folded[i]) rank[i]=strength(i);
        // Slice the pot at each distinct contribution. Odd chips go left of the button first.
        int lower=0;
        while (true) {
            int upper=Integer.MAX_VALUE;
            for (int n:paid) if (n>lower) upper=Math.min(upper,n);
            if (upper==Integer.MAX_VALUE) break;
            int best=-1,amount=0,winners=0;
            for (int i=0;i<N;i++) if (paid[i]>=upper) {
                amount+=upper-lower;
                if (!folded[i]) {
                    if (rank[i]>best) { best=rank[i]; winners=0; }
                    if (rank[i]==best) winners++;
                }
            }
            for (int k=1;k<=N;k++) {
                int i=(dealer+k)%N;
                if (paid[i]<upper) continue;
                if (winners==0) award[i]+=upper-lower;
                else if (!folded[i] && rank[i]==best) {
                    int share=Math.ceilDiv(amount,winners);
                    award[i]+=share;
                    amount-=share;
                    winners--;
                    if (winners==0) break;
                }
            }
            lower=upper;
        }
        for (int i=0;i<N;i++) stack[i]+=award[i];
    }
    private int bluffs;
    void bot() { bot(PokerBot.Level.NORMAL); }
    private void bot(PokerBot.Level level) {
        int i=actor;
        boolean finalAction=true;
        for (int j=next(i);j!=i;j=next(j)) {
            if (stack[j]>0 && (acted[j]<0 || bet[j]<price)) { finalAction=false; break; }
        }
        var spot=new PokerBot.Situation(hole[i][0],hole[i][1],Arrays.copyOf(board,shown),
                live()-1,pot,Math.min(stack[i],price-bet[i]),price,minRaise(i),limit(i),
                finalAction,price>(shown==0?BIG:0));
        var style=switch(i) {
            case 1 -> PokerBot.Style.NOVA;
            case 2 -> PokerBot.Style.ATLAS;
            default -> PokerBot.Style.JADE;
        };
        var choice=PokerBot.decide(spot,style,level,random.nextLong());
        if (act(choice.amount()) && choice.bluff()) bluffs|=1<<i;
    }

    String request(String command) {
        String[] parts=command.split(" ");
        if (parts.length==3 && parts[1].equals(Long.toString(revision))) {
            String action=parts[2];
            if (done && action.equals("deal")) { start(); revision++; }
            else if (!done && actor!=0) {
                var level=switch(action) {
                    case "step0" -> PokerBot.Level.EASY;
                    case "step","step1" -> PokerBot.Level.NORMAL;
                    case "step2" -> PokerBot.Level.HARD;
                    default -> null;
                };
                if (level!=null) {
                    if (actor<0) advance(); else bot(level);
                    revision++;
                }
            } else if (actor==0) {
                try { if (act(Integer.parseInt(action))) revision++; }
                catch (NumberFormatException ignored) {}
            }
        }
        return snapshot(0)+(done && bluffs!=0?" "+bluffs:"");
    }
    String snapshot(int viewer) {
        var out=new StringJoiner(" ");
        out.add("p").add(Long.toString(revision));
        for (int n:new int[]{hand,Math.floorMod(dealer-viewer,N),actor<0?-1:Math.floorMod(actor-viewer,N),shown,done?1:0,pot,price,minRaise(viewer),showdown?1:0}) out.add(""+n);
        for (int i=0;i<5;i++) out.add(""+(i<shown?board[i]:-1));
        for (int seat=0;seat<N;seat++) {
            int i=(viewer+seat)%N;
            boolean reveal=seated[i] && (i==viewer || showdown && !folded[i]);
            int category=reveal && shown>=3?category(i):-1;
            for (int n:new int[]{stack[i],bet[i],paid[i],award[i],seated[i]?folded[i]?1:0:2,
                    move[i],reveal?hole[i][0]:-1,reveal?hole[i][1]:-1,category}) out.add(""+n);
        }
        return out.toString();
    }

    static final class Tables {
        private final SecureRandom random=new SecureRandom();
        private final LinkedHashMap<UUID,Holdem> games=new LinkedHashMap<>(16,.75f,true);
        private void save(MineBank bank,UUID account,Holdem game) throws java.io.IOException {
            if (!game.done || game.recorded) return;
            bank.practiceHand(account,game);
            game.recorded=true;
        }
        String play(UUID account,String command,MineBank bank) throws java.io.IOException {
            var table=games.computeIfAbsent(account,id->new Holdem(random));
            if (games.size()>256) games.pollFirstEntry();
            save(bank,account,table);
            String result=table.request(command);
            save(bank,account,table);
            return result;
        }
    }
}
