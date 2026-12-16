package pixelpc;

import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;

public class MineIdStoreTest {
    private static void newsletters(Path dir) throws Exception {
        var mail=new MineMail(dir);
        UUID a=UUID.randomUUID(), b=UUID.randomUUID();
        mail.request(a,"create","alpha",0);
        mail.request(b,"create","beta",0);
        long start=1_000_000L;
        String first=mail.news(a,"list","",start);
        assert mail.news(a,"list","",start+86399).equals(first);
        var inbox=MailNews.decode(first,start);
        assert inbox.folder(false).size()==2 && inbox.folder(true).isEmpty();
        var letter=inbox.folder(false).getFirst();
        mail.news(a,"read",Long.toString(letter.id()),start);
        mail.news(a,"mute","BiMine",start);
        var restored=new MineMail(dir);
        var next=MailNews.decode(restored.news(a,"list","",start+3*86400),start);
        assert next.folder(true).size()==1;
        assert next.folder(false).stream().anyMatch(l->l.id()==letter.id() && l.read());
        assert next.folder(false).stream().filter(l->l.topic().sender==MailNews.Sender.BiMine).count()==1;
        assert next.folder(false).size()==3 && next.muted(MailNews.Sender.BiMine);
        var other=MailNews.decode(restored.news(b,"list","",start+3*86400),start);
        assert !other.muted(MailNews.Sender.BiMine) && other.folder(true).isEmpty();
        assert other.folder(false).stream().noneMatch(MailNews.Letter::read);
        restored.news(a,"resume","BiMine",start+3*86400);
        var resumed=MailNews.decode(restored.news(a,"list","",start+3*86400+1),start);
        assert resumed.folder(false).size()==4 && resumed.folder(true).size()==1;
    }

    public static void main(String[] args) throws Exception {
        Path root=Files.createTempDirectory("mineid");
        UUID owner=UUID.randomUUID(), other=UUID.randomUUID();
        AtomicLong now=new AtomicLong();
        var a=Workstation.resolve(root,owner,"overworld",1);
        var b=Workstation.resolve(root,owner,"overworld",2);
        MineIdStore.Result first;
        try {
            newsletters(root.resolve("news"));
            try (var store=new MineIdStore(root,now::get)) {
                assert store.submit(owner,true,"../x","0000").join().status().equals("name");
                assert store.submit(owner,true,"Alex","abc").join().status().equals("pin");
                var register=store.submit(owner,true,"Alex","012345");
                var duplicate=store.submit(other,true,"aLeX","2345");
                first=register.join();
                assert first.status().equals("ok") && duplicate.join().status().equals("taken");
                assert !first.account().equals(a.account()) && !first.account().equals(b.account());
                assert !Files.readAllLines(root.resolve("id-alex.txt")).contains("012345");
                new MineProfile("Alex MC","hello",3).save(root,first.account());
                assert store.submit(other,false,"Alex","012345").join().status().equals("invalid");
                assert store.submit(owner,false,"alex","012345").join().equals(first);
            }
            try (var store=new MineIdStore(root,now::get)) {
                for (int i=1;i<=5;i++) {
                    var result=store.submit(owner,false,"Alex","9999").join();
                    assert result.status().equals(i==5?"wait":"invalid");
                    now.addAndGet(1_000_000_000L);
                }
                assert store.submit(owner,false,"Alex","012345").join().status().equals("wait");
                now.addAndGet(30_000_000_000L);
                var restored=store.submit(owner,false,"ALEX","012345").join();
                assert first.equals(restored);
                assert MineProfile.load(root,restored.account()).name().equals("Alex MC");
                var second=store.submit(owner,true,"Alex_Work","012345").join();
                assert second.status().equals("ok") && !second.account().equals(first.account());
                assert MineProfile.load(root,second.account()).equals(MineProfile.DEFAULT);
                var id=first.account();
                var viewer=second.account();
                assert store.banking(owner,id,"bi:mail").join().message().equals("no-mail");
                assert store.mail(viewer,"create","workbox").join().startsWith("workbox@minemail|");
                assert store.mail(id,"status","").join().startsWith("|");
                assert store.banking(owner,viewer,"bi:mail").join().message().startsWith("ok ");
                assert store.banking(owner,viewer,"bi:mail").join().message().startsWith("sync ");
                assert store.banking(owner,id,"bi:open 0 0 0 1").join().message().startsWith("ok ");
                assert store.mail(id,"create","alex").join().startsWith("alex@minemail|");
                var base=MineProfile.load(root,id);
                var initial=store.mailAppearance(id,base,null).join();
                assert initial.name().equals("Alex MC") && initial.color()==3 && initial.bio().isEmpty();
                var pixels=Base64.getEncoder().encodeToString(new byte[MineProfile.AVATAR*MineProfile.AVATAR*2]);
                var custom=new MineProfile("Почта","",5,MineProfile.ONLINE,"",pixels,"");
                assert store.mailAppearance(id,base,custom.encode()).join().equals(custom);
                var updates=MailNews.decode(store.mailNews(id,"list","").join(),0);
                assert updates.folder(false).stream().anyMatch(l->l.topic()==MailNews.Topic.updated);
                var registrations=MailNews.decode(store.mailNews(viewer,"list","").join(),0);
                assert registrations.folder(false).stream().filter(l->l.topic()==MailNews.Topic.joined).count()==1;
                assert registrations.folder(false).stream().noneMatch(l->l.topic()==MailNews.Topic.updated);
                assert new MineMail(root).appearance(id,MineProfile.DEFAULT,null).equals(custom);
                assert store.mailAppearance(viewer,MineProfile.DEFAULT,null).join().name().equals("workbox");
                assert store.mail(id,"status","").join().startsWith("alex@minemail|");
                assert MineProfile.load(root,id).equals(base);
                assert store.banking(owner,id,"bi:mail").join().message().startsWith("sync ");
                assert store.banking(owner,id,"bi:profile alex").join().message().startsWith("profile Alex true false ");
                assert store.banking(owner,viewer,"bi:profile Alex").join().message().equals("hidden");
                assert store.banking(owner,id,"bi:privacy 1 0 0 2").join().message().startsWith("ok ");
                assert store.banking(owner,viewer,"bi:profile aLeX").join().message().startsWith("profile Alex false true ");
                assert store.banking(owner,viewer,"bi:profile Unknown").join().message().equals("hidden");
                try {
                    store.banking(other,id,"bi:privacy 2 0 0 1").join();
                    throw new AssertionError("Owner mismatch accepted");
                } catch (java.util.concurrent.CompletionException expected) {
                    assert expected.getCause() instanceof NoSuchElementException;
                }
                assert !Files.readAllLines(root.resolve("id-alex.txt")).get(4)
                    .equals(Files.readAllLines(root.resolve("id-alex_work.txt")).get(4));
            }
            try (var otherWorld=new MineIdStore(root.resolve("another-world"))) {
                assert otherWorld.submit(owner,false,"Alex","012345").join().status().equals("invalid");
            }
        } finally {
            try (var files=Files.walk(root)) {
                for (var file:files.sorted(Comparator.reverseOrder()).toList()) Files.delete(file);
            }
        }
        System.out.println("MineID persistence, duplicate names, ownership, cooldown and world isolation passed");
    }
}
