package pixelpc.client;

import java.math.BigDecimal;
import java.math.MathContext;

final class PhoneCalc {
    static final String KEYS="C<*/789-456+123=0.";
    private String display="0";
    private BigDecimal left;
    private char operation;
    private boolean fresh=true;

    String display() { return display; }

    void press(char key) {
        if (key=='C' || display.equals("ERR")) {
            display="0";
            fresh=true;
            left=null;
            if (key=='C') return;
        }
        if (key=='<') {
            if (!fresh) display=display.length()<2?"0":display.substring(0,display.length()-1);
        } else if (Character.isDigit(key) || key=='.') {
            if (fresh) display="0";
            fresh=false;
            if (display.length()>=13 || key=='.' && display.contains(".")) return;
            display=display.equals("0") && key!='.'?String.valueOf(key):display+key;
        } else if ("+-*/=".indexOf(key)>=0) {
            BigDecimal value=new BigDecimal(display);
            if (left!=null && !fresh) {
                var precision=new MathContext(10);
                try {
                    value=switch (operation) {
                        case '+' -> left.add(value,precision);
                        case '-' -> left.subtract(value,precision);
                        case '*' -> left.multiply(value,precision);
                        default -> left.divide(value,precision);
                    };
                } catch (ArithmeticException invalid) { display="ERR"; return; }
                value=value.stripTrailingZeros();
                int digits=value.precision()-value.scale();
                display=digits>=-5 && digits<=13?value.toPlainString():value.toString();
            }
            left=key=='='?null:value;
            operation=key;
            fresh=true;
        }
    }
}
