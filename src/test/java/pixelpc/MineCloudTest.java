package pixelpc;

import java.util.*;
import java.nio.file.*;

public class MineCloudTest {
    public static void main(String[] args) throws Exception {
        var world=Files.createTempDirectory("cloud-world");
        try {
            var account=UUID.randomUUID();
            var owner=UUID.randomUUID();
            var user=new MineBank.User(account,"Test");
            var bank=new MineBank(world);
            assert bank.execute(owner,user,"cloud 0 1",n->null,1).plan()==CloudPlan.Free;
            var daily=bank.execute(owner,user,"daily 0",n->null,1);
            var basic=bank.execute(owner,user,"cloud 1 1",n->null,2);
            assert basic.plan()==CloudPlan.Basic && basic.wallet().balance()==daily.wallet().balance()-500;
            assert basic.message().contains(" cloud1 ");
            for (String cmd:List.of("cloud 1 1","cloud 2 1","cloud 2 3","cloud 2 0","cloud 2 9","cloud 2 -1")) {
                var refused=bank.execute(owner,user,cmd,n->null,3);
                assert refused.plan()==CloudPlan.Basic && refused.wallet().equals(basic.wallet());
            }
            bank=new MineBank(world);
            assert bank.execute(owner,user,"sync",n->null,4).plan()==CloudPlan.Basic;
            bank.execute(owner,user,"daily 2",n->null,90000);
            var plus=bank.execute(owner,user,"cloud 3 2",n->null,90001);
            assert plus.plan()==CloudPlan.Plus && plus.wallet().balance()==500;
            assert bank.execute(owner,user,"cloud 4 1",n->null,90002).plan()==CloudPlan.Plus;
            var other=new MineBank.User(UUID.randomUUID(),"Other");
            assert bank.execute(owner,other,"sync",n->null,5).plan()==CloudPlan.Free;

            var server=Drive.cloud(world,other.id(),CloudPlan.Free);
            server.load();
            var bytes=new ArrayList<byte[]>();
            var first=Drive.remote(server.snapshot(),bytes::add,null,CloudPlan.Free);
            var viewer=Drive.remote(server.snapshot(),null,null,CloudPlan.Free);
            assert first.put(0,0,"Files",true).isEmpty();
            var source=new Drive.Entry(0,0,"Copy.txt",false,"a".repeat(1024));
            assert first.copy(1,source).isEmpty();
            assert first.used()==5 && first.put(0,0,"Full",true).equals("noSpace");
            for (var b:bytes) assert server.apply(b) && viewer.follow(b);
            assert viewer.readOnly() && viewer.get(2).body().equals(source.body());
            bytes.clear();
            first.upgrade(CloudPlan.Premium);
            assert first.copy(0,source).isEmpty();
            assert !server.apply(bytes.getFirst());
            server.upgrade(CloudPlan.Basic);
            assert server.apply(bytes.getFirst());
            var second=Drive.cloud(world,other.id(),CloudPlan.Basic);
            second.load();
            assert second.used()==9 && second.get(2).body().equals(source.body());
            for (var d:List.of(Drive.cloud(world,account,CloudPlan.Plus),
                    Drive.cloud(world.resolve("another"),other.id(),CloudPlan.Basic))) {
                d.load();
                assert d.list(0).isEmpty();
            }
            System.out.println("MineCloud: billing, replay, quota, account isolation and recovery passed");
        } finally {
            try (var files=Files.walk(world)) {
                for (var f:files.sorted(Comparator.reverseOrder()).toList()) Files.delete(f);
            }
        }
    }
}
