package pixelpc;

// Permanent account upgrades. Prices are cumulative, in hundredths of a MineCoin.
public enum CloudPlan {
    Free(5,0), Basic(50,500), Plus(200,1500), Premium(1024,4000);
    public final int capacity, price;
    CloudPlan(int capacity,int price) { this.capacity=capacity; this.price=price; }
    public String label() { return name()+" · "+(capacity==1024?"1 TB":capacity+" GB"); }
    public static CloudPlan of(int index) {
        if (index<0 || index>=values().length) throw new IllegalArgumentException("Invalid cloud plan");
        return values()[index];
    }
}
