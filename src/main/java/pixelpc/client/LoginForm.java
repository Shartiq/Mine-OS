package pixelpc.client;

final class LoginForm {
    boolean register, pending;
    int field;
    String name="", pin="", confirm="", error="";

    void clearSecrets() { pin=confirm=""; }
    void mode(boolean create) {
        register=create;
        clearSecrets();
        error="";
        field=name.isEmpty()?0:1;
    }
    int fields() { return register?3:2; }
    void tab(boolean backwards) { field=Math.floorMod(field+(backwards?-1:1),fields()); }
    void type(String value) {
        if (pending) return;
        if (field==0) {
            if (!value.matches("[a-zA-Z0-9_]+") || name.length()+value.length()>16) {
                error="name";
                return;
            }
            name+=value;
        } else {
            if (!value.matches("[0-9]+") || (field==1?pin:confirm).length()+value.length()>8) {
                error="pin";
                return;
            }
            if (field==1) pin+=value; else confirm+=value;
        }
        error="";
    }
    void erase() {
        if (pending) return;
        if (field==0 && !name.isEmpty()) name=name.substring(0,name.length()-1);
        if (field==1 && !pin.isEmpty()) pin=pin.substring(0,pin.length()-1);
        if (field==2 && !confirm.isEmpty()) confirm=confirm.substring(0,confirm.length()-1);
        error="";
    }
    boolean valid() {
        if (name.length()<3) { field=0; error="name"; }
        else if (pin.length()<4) { field=1; error="pin"; }
        else if (register && !pin.equals(confirm)) { field=2; confirm=""; error="mismatch"; }
        else { error=""; return true; }
        return false;
    }
}
