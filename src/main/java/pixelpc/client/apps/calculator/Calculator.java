package pixelpc.client.apps.calculator;

import java.math.BigDecimal;
import java.math.MathContext;

final class Calculator {
    static final String[] KEYS = {"C<÷×","789-","456+","123=","0."};
    private static final MathContext PRECISION = new MathContext(12);
    private String display = "0";
    private BigDecimal left;
    private char op;
    private boolean replace = true;

    String display() { return display; }
    String operator() { return op == 0 ? "" : String.valueOf(op); }

    void press(char key) {
        if (key=='C' || display.equals("Error")) {
            left=null;
            op=0;
            display="0";
            replace=true;
            if (key=='C') return;
        }
        if (key=='<') {
            if (!replace) display=display.length()>1 ? display.substring(0,display.length()-1) : "0";
            return;
        }
        if (key>='0' && key<='9' || key=='.') {
            if (replace) display="0";
            replace=false;
            if (display.length()>=13 || key=='.' && display.contains(".")) return;
            display=display.equals("0") && key!='.' ? String.valueOf(key) : display+key;
            return;
        }
        if ("+-×÷=".indexOf(key)<0) return;
        BigDecimal value=new BigDecimal(display);
        if (!replace && left!=null) {
            try {
                value=switch(op) {
                    case '+' -> left.add(value,PRECISION);
                    case '-' -> left.subtract(value,PRECISION);
                    case '×' -> left.multiply(value,PRECISION);
                    case '÷' -> left.divide(value,PRECISION);
                    default -> value;
                };
            } catch (ArithmeticException ex) {
                display="Error";
                left=null;
                op=0;
                replace=true;
                return;
            }
        }
        display=value.stripTrailingZeros().toString();
        if (display.contains("E") && value.scale() < 20 && value.precision()-value.scale()<=13)
            display=value.stripTrailingZeros().toPlainString();
        replace=true;
        left=key=='=' ? null : value;
        op=key=='=' ? 0 : key;
    }
}
