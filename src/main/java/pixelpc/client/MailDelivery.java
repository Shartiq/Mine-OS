package pixelpc.client;

import java.util.UUID;

final class MailDelivery {
    static boolean accept(String action,String target,UUID account,boolean guest) {
        return switch(action) {
            case "mail","mailNews","mailProfile" -> !guest && account.toString().equals(target);
            default -> true;
        };
    }
}
