package fr.eemicraft.studio;

import java.time.DayOfWeek;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Pose;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

/**
 * Personnages d'un studio animé : employés assis à leur bureau (passagers d'un siège invisible, comme les places des
 * manèges de la fête), testeurs sur les poufs, ingénieur du son, streamer, acteur de motion capture, clients qui
 * viennent acheter une boîte de jeu à la borne. Plus les points cliquables des objets cachés. N'existe que si un
 * joueur est près du studio (comme {@link Show}).
 */
final class Staff {
    static final String EGG = "studio_egg_";

    final EemiStudio pl;
    final int parcel;
    final Show show;
    private final Random rnd = new Random();
    private final List<Mannequin> seated = new ArrayList<>();
    private final List<Entity> extras = new ArrayList<>();
    private Mannequin actor, streamer, client;
    private ItemDisplay fox, candle;
    /** Pas de 2 ticks : costume de renard porté encore n pas ; pose de l'acteur ; trajet du client. */
    private int foxSteps, poseSteps, clientStep, clientWait;
    private boolean candleLit;
    private final double[] clientFrom, clientTo;

    Staff(EemiStudio pl, int parcel, Show show, PData d) {
        this.pl = pl;
        this.parcel = parcel;
        this.show = show;
        Set<String> b = d.bought;
        int max = Math.max(0, pl.getConfig().getInt("employes.max-per-studio", 40));
        boolean anass = false;
        for (Show.Seat s : show.seats) {
            if (seated.size() >= max) break;
            if (s.part.tag instanceof Props.SeatTag t) {
                // testeurs : un pouf sur deux
                if (t.poste().equals("qa") && t.index() % 2 == 1) continue;
                boolean isAnass = !anass && t.poste().equals(Props.ANASS_POSTE) && t.index() == 0;
                Mannequin m = person(seatLoc(s), isAnass ? "&bAnass" : null);
                if (m == null) continue;
                if (!show.boardAt(s, m)) {
                    m.remove();
                    continue;
                }
                anass |= isAnass;
                m.setRotation(yaw(t.yaw()), 8f);
                if (isAnass) m.addScoreboardTag("studio_anass");
                seated.add(m);
            } else if ("canape".equals(s.part.tag) && streamer == null) {
                streamer = person(seatLoc(s), null);
                if (streamer != null && show.boardAt(s, streamer)) {
                    streamer.setRotation(yaw(180), 0f);
                    // le streamer est assis au milieu du canapé : un clic sur lui compte comme un clic sur le canapé
                    streamer.addScoreboardTag("studio_streamer");
                    streamer.addScoreboardTag(pl.parcelTag(parcel));
                }
                else if (streamer != null) {
                    streamer.remove();
                    streamer = null;
                }
            }
        }
        if (b.contains("mocap")) {
            actor = person(loc(9.5, Geo.FLOOR + 1, 40.5, 0), null);
            if (actor != null) {
                actor.addScoreboardTag("studio_acteur");
                actor.addScoreboardTag(pl.parcelTag(parcel));
            }
        }
        // points cliquables des objets cachés (frigo, canapé, écran d'Anass) et chandelle du comptoir
        for (Ride r : show.rides) {
            for (Ride.Part p : r.parts) {
                if (p.tag instanceof String id) {
                    String egg = switch (id) {
                        case "frigo" -> "flacon";
                        case "canape" -> "canape";
                        case "ecran_anass" -> "chatgpt";
                        default -> null;
                    };
                    if (egg != null) eggPoint(egg, p.pu, p.py - 0.4, p.pv, id.equals("canape") ? 2.6f : 1.0f, id.equals("frigo") ? 1.9f : 0.9f);
                }
            }
        }
        if (b.contains("batiment")) {
            candle = pl.spawn(loc(19.5, Geo.FLOOR + 2.15, 12.5, 0), ItemDisplay.class, e -> {
                e.setItemStack(item("chandelle", Material.CANDLE));
                e.setBrightness(new Display.Brightness(13, 15));
                e.setTransformation(scaled(0.45f));
            });
            if (candle != null) extras.add(candle);
            eggPoint("chandelle", 19.5, Geo.FLOOR + 2, 12.5, 0.5f, 0.5f);
            updateCandle();
        }
        clientFrom = new double[]{(Defs.GATE_U1 + Defs.GATE_U2 + 1) / 2.0, 0.5};
        clientTo = new double[]{Defs.COLLECTOR[0] - 1.0, Defs.COLLECTOR[1] + 0.5};
    }

    // ------------------------------------------------------------------ apparition

    Location loc(double u, double y, double v, double localYaw) {
        Location l = pl.at(parcel, u, y, v);
        l.setYaw(yaw(localYaw));
        return l;
    }

    float yaw(double localYaw) {
        return (float) (localYaw + pl.geo.yawInto(parcel));
    }

    private Location seatLoc(Show.Seat s) {
        return show.seatLocation(s, pl.serverTick / 20.0);
    }

    private Mannequin person(Location l, String name) {
        return pl.spawn(l, Mannequin.class, m -> {
            m.setAI(false);
            m.setGravity(false);
            m.setInvulnerable(true);
            m.setSilent(true);
            m.setCollidable(false);
            m.setImmovable(true);
            m.setDescription(Component.empty());
            m.setProfile(pl.visitorProfile());
            if (name != null) {
                m.customName(U.c(name));
                m.setCustomNameVisible(true);
            } else m.setCustomNameVisible(false);
        });
    }

    private void eggPoint(String egg, double u, double y, double v, float w, float h) {
        Interaction it = pl.spawn(pl.at(parcel, u, y, v), Interaction.class, e -> {
            e.setInteractionWidth(w);
            e.setInteractionHeight(h);
            e.setResponsive(true);
            e.addScoreboardTag(EGG + egg);
            e.addScoreboardTag(pl.parcelTag(parcel));
        });
        if (it != null) extras.add(it);
    }

    ItemStack item(String model, Material fallback) {
        return pl.packOn() ? Show.modelItem(model, -1) : new ItemStack(fallback);
    }

    static Transformation scaled(float s) {
        return new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(s, s, s), new AxisAngle4f());
    }

    // ------------------------------------------------------------------ animation (tous les 2 ticks)

    void tick() {
        for (Mannequin m : seated) {
            if (!m.isValid()) continue;
            // ils tapent au clavier, et lèvent parfois la tête
            if (rnd.nextInt(14) == 0) m.swingMainHand();
            if (rnd.nextInt(90) == 0) m.setRotation(m.getYaw(), rnd.nextBoolean() ? -10f : 12f);
        }
        if (streamer != null && streamer.isValid() && rnd.nextInt(40) == 0) streamer.swingMainHand();
        actorTick();
        clientTick();
    }

    /** L'acteur enchaîne des poses ; de temps en temps il porte la tête du costume de renard (objet caché). */
    private void actorTick() {
        if (actor == null || !actor.isValid()) return;
        if (foxSteps > 0 && --foxSteps == 0 && fox != null) {
            fox.remove();
            fox = null;
        }
        if (--poseSteps > 0) return;
        poseSteps = 20 + rnd.nextInt(40);
        Location l = actor.getLocation();
        l.setYaw(l.getYaw() + (rnd.nextBoolean() ? 45f : -45f));
        actor.teleport(l);
        if (fox == null) {
            Pose[] poses = {Pose.STANDING, Pose.STANDING, Pose.SNEAKING};
            Pose p = poses[rnd.nextInt(poses.length)];
            if (Mannequin.validPoses().contains(p)) actor.setPose(p, true);
            if (rnd.nextBoolean()) actor.swingMainHand();
            else actor.swingOffHand();
        } else {
            actor.setPose(Pose.STANDING, true);
            actor.swingMainHand();
            fox.teleport(foxLoc());
        }
    }

    /** Toutes les 15 s environ (appelé par le plugin) : l'acteur enfile peut-être le costume pour 40 s. */
    void maybeFox(double chance, int seconds) {
        if (actor == null || !actor.isValid() || fox != null || rnd.nextDouble() >= chance) return;
        actor.setPose(Pose.STANDING, true);
        fox = pl.spawn(foxLoc(), ItemDisplay.class, e -> {
            e.setItemStack(item("tete_renard", Material.ORANGE_TERRACOTTA));
            e.setBrightness(new Display.Brightness(13, 15));
            e.setTransformation(scaled(pl.packOn() ? 0.7f : 0.5f));
        });
        if (fox != null) foxSteps = seconds * 10;
    }

    boolean foxOn() {
        return fox != null && fox.isValid();
    }

    private Location foxLoc() {
        Location l = actor.getLocation().add(0, 1.72, 0);
        l.setPitch(0);
        return l;
    }

    /** Un client vient de la grille à la borne, attend, repart avec une boîte de jeu. */
    private void clientTick() {
        if (client == null) {
            if (rnd.nextInt(150) != 0) return;
            client = person(loc(clientFrom[0], Geo.FLOOR + 1, clientFrom[1], 0), null);
            clientStep = 0;
            clientWait = 0;
            return;
        }
        if (!client.isValid()) {
            client = null;
            return;
        }
        double[] z = clientStep == 0 ? clientTo : clientFrom;
        if (clientStep == 1) {
            if (++clientWait < 30) return;
            if (clientWait == 30) {
                client.getEquipment().setItem(EquipmentSlot.HAND, item("boite_jeu", Material.BOOK));
                client.swingMainHand();
            }
            clientStep = 2;
            return;
        }
        Location cur = client.getLocation();
        double[] uv = local(cur);
        double du = z[0] - uv[0], dv = z[1] - uv[1], dist = Math.hypot(du, dv);
        if (dist < 0.3) {
            if (clientStep == 0) clientStep = 1;
            else {
                client.remove();
                client = null;
            }
            return;
        }
        double k = Math.min(1, 0.24 / dist);
        double nu = uv[0] + du * k, nv = uv[1] + dv * k;
        double yawLocal = Math.toDegrees(Math.atan2(-du, dv));
        Location to = loc(nu, Geo.FLOOR + 1, nv, yawLocal);
        client.teleport(to);
    }

    private double[] local(Location l) {
        // inverse de Geo.wxd / wzd
        double u0 = pl.geo.wxd(parcel, 0, 0), v0 = pl.geo.wzd(parcel, 0, 0);
        boolean n = pl.geo.north(parcel);
        return new double[]{n ? u0 - l.getX() : l.getX() - u0, n ? v0 - l.getZ() : l.getZ() - v0};
    }

    // ------------------------------------------------------------------ chandelle

    /** Chandelle de Mathilde : allumée du vendredi 18 h au samedi 19 h (heure de Paris). */
    static boolean shabbat() {
        ZonedDateTime t = ZonedDateTime.now(ZoneId.of("Europe/Paris"));
        return (t.getDayOfWeek() == DayOfWeek.FRIDAY && t.getHour() >= 18) || (t.getDayOfWeek() == DayOfWeek.SATURDAY && t.getHour() < 19);
    }

    /** Appelé chaque minute : allume ou éteint la chandelle. */
    void updateCandle() {
        if (candle == null || !candle.isValid()) return;
        boolean lit = shabbat() || pl.getConfig().getBoolean("secrets.chandelle-toujours", false);
        if (lit == candleLit && candle.getItemStack() != null && !candle.getItemStack().getType().isAir()) return;
        candleLit = lit;
        candle.setItemStack(item(lit ? "chandelle_allumee" : "chandelle", lit ? Material.TORCH : Material.CANDLE));
        candle.setBrightness(new Display.Brightness(lit ? 15 : 12, 15));
    }

    boolean candleLit() {
        return candleLit;
    }

    int size() {
        return seated.size() + (actor != null ? 1 : 0) + (streamer != null ? 1 : 0) + (client != null ? 1 : 0);
    }

    void stop() {
        for (Mannequin m : seated) if (m.isValid()) m.remove();
        seated.clear();
        for (Entity e : extras) if (e.isValid()) e.remove();
        extras.clear();
        for (Entity e : new Entity[]{actor, streamer, client, fox}) if (e != null && e.isValid()) e.remove();
        actor = streamer = client = null;
        fox = null;
    }
}
