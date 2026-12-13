package pixelpc.client;

public class LoginFormTest {
    public static void main(String[] args) {
        var form=new LoginForm();
        assert !form.valid() && form.field==0;
        form.mode(true);
        form.type("Player_1");
        form.tab(false);
        form.type("wrong");
        assert form.pin.isEmpty();
        form.type("0123");
        form.tab(false);
        form.type("0124");
        assert !form.valid() && form.field==2 && form.confirm.isEmpty();
        form.type("0123");
        assert form.valid();
        form.mode(false);
        assert form.pin.isEmpty() && form.confirm.isEmpty() && form.field==1;
        form.type("12345");
        form.erase();
        assert form.pin.equals("1234") && form.valid();
        form.tab(true);
        assert form.field==0;
        form.tab(true);
        assert form.field==1;
        form.pending=true;
        form.clearSecrets();
        form.type("1111");
        assert form.pin.isEmpty();
        System.out.println("MineID form validation, field switching and PIN clearing passed");
    }
}
