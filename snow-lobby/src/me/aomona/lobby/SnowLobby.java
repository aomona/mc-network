package me.aomona.lobby;

import java.io.*;
import java.util.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.*;
import org.bukkit.plugin.java.JavaPlugin;

public final class SnowLobby extends JavaPlugin implements Listener {
    private World world;
    private final Set<UUID> moving = new HashSet<>();
    private record Gate(int dx, int dz, String server, String label, String block, NamedTextColor color) {}
    private static final List<Gate> GATES = List.of(
        new Gate(0,-1,"survival","SURVIVAL   /s1","EMERALD_BLOCK",NamedTextColor.GREEN),
        new Gate(-1,0,"creative_flat","FLAT   /c1","DIAMOND_BLOCK",NamedTextColor.AQUA),
        new Gate(1,0,"creative_seed","SEED   /c2","AMETHYST_BLOCK",NamedTextColor.LIGHT_PURPLE));

    private void put(int x,int y,int z,String material) {
        var block = world.getBlockAt(x,y,z);
        block.setType(Material.valueOf(material),false);
        if (block.getBlockData() instanceof org.bukkit.block.data.type.Leaves leaves) {
            leaves.setPersistent(true);
            block.setBlockData(leaves,false);
        }
    }

    private Location spawn() { return new Location(world,0.5,65,0.5,180,0); }

    @Override public void onEnable() {
        world = getServer().getWorlds().getFirst();
        if (!world.getName().equals("snow_plaza")) throw new IllegalStateException("Requires dedicated snow_plaza world");
        // Keep the small plaza loaded so nonpersistent gate labels survive empty periods.
        for (int x=-2;x<2;x++) for (int z=-2;z<2;z++) world.addPluginChunkTicket(x,z,this);
        world.setSpawnLocation(spawn());
        world.setGameRule(GameRules.RESPAWN_RADIUS,0);
        world.setGameRule(GameRules.SPAWN_MOBS,false);
        world.setGameRule(GameRules.ADVANCE_TIME,false);
        world.setGameRule(GameRules.ADVANCE_WEATHER,false);
        world.setStorm(false);
        world.setTime(12500);
        world.getWorldBorder().setCenter(.5,.5);
        world.getWorldBorder().setSize(63);
        for (int x=-31; x<=31; x++) for (int z=-31; z<=31; z++) {
            int a=Math.abs(x), b=Math.abs(z), r=a*a+b*b;
            String floor="SNOW_BLOCK";
            if (Math.min(a,b)<=3) floor=Math.min(a,b)==3 ? "POLISHED_DEEPSLATE" : "SPRUCE_PLANKS";
            if (r<=64) floor=r>48 ? "DARK_PRISMARINE" : "SMOOTH_QUARTZ";
            if (r<=36 && (x==0 || z==0 || a==b)) floor=r>=25 ? "SEA_LANTERN" : "BLUE_ICE";
            put(x,64,z,floor);
            if (Math.max(a,b)==31) put(x,65,z,"SPRUCE_FENCE");
        }
        SnowGarden.build(this::put);
        for (Gate g : GATES) arch(g);
        getServer().getMessenger().registerOutgoingPluginChannel(this,"BungeeCord");
        getServer().getPluginManager().registerEvents(this,this);
        getLogger().info("Snow plaza ready with three gates");
    }

    private void arch(Gate g) {
        int x=20*g.dx, z=20*g.dz;
        for (int i=-3;i<=3;i++) {
            int px=x+i*g.dz, pz=z-i*g.dx;
            put(px,64,pz,g.block);
            for (int h=1;h<=7;h++) {
                if (Math.abs(i)==3 && h<=5) put(px,64+h,pz,h==1 || h==5 ? g.block : "QUARTZ_PILLAR");
                if (h==7-Math.abs(i)/2) {
                    put(px,64+h,pz,i%2==0 ? "SEA_LANTERN" : g.block);
                    put(px,65+h,pz,"SNOW_BLOCK");
                }
            }
        }
        var pos=new Location(world,x+.5-g.dx,69,z+.5-g.dz);
        world.getNearbyEntities(pos,1,1,1,e -> e.getScoreboardTags().contains("snow_gate")).forEach(Entity::remove);
        world.spawn(pos,TextDisplay.class, label -> {
            label.addScoreboardTag("snow_gate");
            label.text(Component.text(g.label,g.color));
            label.setBillboard(Display.Billboard.CENTER);
            label.setShadowed(true);
            label.setPersistent(false);
        });
    }

    @EventHandler public void join(PlayerJoinEvent event) {
        var p=event.getPlayer();
        p.setGameMode(GameMode.ADVENTURE);
        p.teleport(spawn());
        p.sendMessage(Component.text("雪の広場  ❄  正面 /s1 サバイバル   左 /c1 フラット   右 /c2 シード", NamedTextColor.AQUA));
    }

    @EventHandler public void protect(EntityDamageEvent event) { event.setCancelled(true); }
    @EventHandler public void move(PlayerMoveEvent event) throws IOException {
        if (!event.hasChangedBlock()) return;
        Player player=event.getPlayer();
        var to=event.getTo();
        if (to.getY()<60) { event.setTo(spawn()); return; }
        for (Gate g : GATES) {
            if (Math.abs(to.getBlockX()-20*g.dx)>2*Math.abs(g.dz)
                    || Math.abs(to.getBlockZ()-20*g.dz)>2*Math.abs(g.dx)
                    || to.getY()>68) continue;
            UUID id=player.getUniqueId();
            if (!moving.add(id)) return;
            getServer().getScheduler().runTaskLater(this, () -> moving.remove(id),60);
            var bytes=new ByteArrayOutputStream();
            try (var out=new DataOutputStream(bytes)) {
                out.writeUTF("Connect");
                out.writeUTF(g.server);
            }
            player.sendPluginMessage(this,"BungeeCord",bytes.toByteArray());
        }
    }
}
