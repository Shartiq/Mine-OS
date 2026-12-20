package pixelpc;

import java.util.WeakHashMap;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;

final class TvReports {
    private static final WeakHashMap<ServerPlayer,Integer> last=new WeakHashMap<>();

    static void request(ServerPlayer p,String target) {
        if (p.isSpectator() || !p.isAlive() || p.isRemoved() || !ServerPlayNetworking.canSend(p,Control.TYPE)) return;
        var level=p.level();
        int tick=level.getServer().getTickCount();
        var previous=last.get(p);
        if (previous!=null && tick-previous<10) return;
        last.put(p,tick);
        BlockPos pos;
        try { pos=BlockPos.of(Long.parseLong(target)); }
        catch (NumberFormatException bad) { return; }
        if (!(p.isWithinBlockInteractionRange(pos,1.0) || TvRemote.aimed(p,pos)) || !level.hasChunkAt(pos)) return;
        var state=level.getBlockState(pos);
        if (!TelevisionBlock.isOn(state)) return;
        TvBulletin report;
        switch (TelevisionBlock.channel(state)) {
            case 3 -> {
                var area=new AABB(pos).inflate(32);
                int villagers=level.getEntitiesOfClass(Villager.class,area,Villager::isAlive).size();
                int guards=level.getEntitiesOfClass(IronGolem.class,area,IronGolem::isAlive).size();
                report=new TvBulletin(3,level.isRaided(pos)?2:level.isVillage(pos)?1:0,villagers,guards);
            }
            case 4 -> {
                int type=!level.canHaveWeather()?TvBulletin.UNAVAILABLE:
                    switch (level.getBiome(pos).value().getPrecipitationAt(pos,level.getSeaLevel())) {
                        case SNOW -> TvBulletin.SNOW;
                        case RAIN -> TvBulletin.RAIN;
                        default -> TvBulletin.DRY;
                    };
                var weather=level.getWeatherData();
                report=TvBulletin.weather(type,weather.isRaining(),weather.isThundering(),
                    level.getGameRules().get(GameRules.ADVANCE_WEATHER),weather.getClearWeatherTime(),weather.getRainTime());
            }
            default -> { return; }
        }
        ServerPlayNetworking.send(p,new Control("tvReport",target,report.encode()));
    }
}
