package fr.eemicraft.studio;

import io.papermc.paper.datacomponent.item.ResolvableProfile;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.GameMode;
import org.bukkit.GameRules;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntitySpawnEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.world.EntitiesUnloadEvent;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

/** Tycoon Studio de jeux vidéo d'EEMICRAFT. Voir CONCEPTION.md et CLAUDE.md (section « Tycoon Studio de jeux vidéo »). */
public final class EemiStudio extends JavaPlugin implements Listener {
    static final String TAG = "eemistudio";

    World world;
    Geo geo;
    Econ econ;
    long serverTick;
    final Random rnd = new Random();

    private final Map<UUID, PData> players = new ConcurrentHashMap<>();
    private UUID[] owners;
    private final Map<Integer, Show> shows = new HashMap<>();
    private final Map<Integer, Staff> staffs = new HashMap<>();
    private final Map<Integer, Map<String, Double>> nextRide = new HashMap<>();
    private final Map<Integer, List<Entity>> statics = new HashMap<>();
    private final Map<Integer, TextDisplay> collectorLabels = new HashMap<>();
    private final Map<UUID, Integer> interactions = new HashMap<>();
    private final Map<Integer, Map<Long, String>> lastPlans = new HashMap<>();
    /** Parcs à reposer en entier au prochain dessin (après une reconstruction de l'allée). */
    private final java.util.Set<Integer> forceFull = new java.util.HashSet<>();
    private final Map<Integer, String> builtSig = new HashMap<>();
    private final Set<Integer> drawing = new HashSet<>();
    private final Set<Integer> redrawAgain = new HashSet<>();
    private final Map<UUID, Long> msgCooldown = new HashMap<>();
    private final Map<String, BlockData> blockCache = new HashMap<>();
    private final Set<String> badStates = new HashSet<>();
    private Placer placer;
    private ExecutorService drawer;
    private NamespacedKey kitKey;
    private File dataFile;
    private int streetVersion;
    private boolean streetReady;
    private boolean spawning;
    private long seconds;
    private List<PData> top = new ArrayList<>();
    /** Skins des employés : profils (textures comprises) des joueurs déjà venus sur le serveur. */
    private final List<ResolvableProfile> skins = new java.util.concurrent.CopyOnWriteArrayList<>();

    // =================================================================== cycle de vie

    @Override
    public void onEnable() {
        saveDefaultConfig();
        kitKey = new NamespacedKey(this, "kit");
        readConfig();
        placer = new Placer(getLogger());
        drawer = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "EemiStudio-dessin");
            t.setDaemon(true);
            return t;
        });
        dataFile = new File(getDataFolder(), "data.yml");
        loadAll();
        createWorld();
        getServer().getPluginManager().registerEvents(this, this);
        Bukkit.getScheduler().runTaskTimer(this, () -> placer.tick(world, Math.max(1, getConfig().getLong("build-ms-per-tick", 8))), 1L, 1L);
        Bukkit.getScheduler().runTaskTimer(this, this::everyTick, 20L, 1L);
        Bukkit.getScheduler().runTaskTimer(this, this::secondTick, 40L, 20L);
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            saveDirty();
            computeTop();
            sendStatus();
        }, 1200L, 1200L);
        Bukkit.getScheduler().runTask(this, this::startup);
        loadSkins();
        getLogger().info("Tycoon studio : " + geo.parcels + " studios, " + players.size() + " comptes, " + Defs.PURCHASES.size() + " achats.");
    }

    @Override
    public void onDisable() {
        stopAllShows();
        removeAllEntities();
        long now = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) {
            PData d = players.get(p.getUniqueId());
            if (d != null) {
                d.lastSeen = now;
                d.dirty = true;
            }
        }
        saveDirty();
        saveData();
        if (drawer != null) drawer.shutdownNow();
    }

    void readConfig() {
        reloadConfig();
        econ = new Econ(getConfig().getDouble("economy.base-wait", 25), getConfig().getDouble("economy.growth", 1.155),
                getConfig().getDouble("economy.rebirth-gain", 0.5), getConfig().getDouble("economy.rebirth-price", 0.25));
        if (geo == null) geo = new Geo(getConfig().getInt("parcels", 10));
    }

    // =================================================================== données

    private void loadAll() {
        YamlConfiguration y = YamlConfiguration.loadConfiguration(dataFile);
        streetVersion = y.getInt("street-version", 0);
        owners = new UUID[geo.parcels];
        File dir = new File(getDataFolder(), "players");
        File[] fs = dir.listFiles((d, n) -> n.endsWith(".yml"));
        if (fs != null) {
            for (File f : fs) {
                try {
                    UUID id = UUID.fromString(f.getName().substring(0, f.getName().length() - 4));
                    players.put(id, PData.load(getDataFolder(), id, getLogger()));
                } catch (IllegalArgumentException ignored) {
                    // fichier étranger
                }
            }
        }
        var ps = y.getConfigurationSection("parcels");
        if (ps != null) {
            for (String k : ps.getKeys(false)) {
                try {
                    int i = Integer.parseInt(k);
                    UUID id = UUID.fromString(ps.getString(k, ""));
                    if (i >= 0 && i < owners.length) owners[i] = id;
                    else getLogger().warning("Studio " + i + " hors de l'avenue actuelle (" + geo.parcels + ") : proprietaire " + id + " ignore.");
                } catch (IllegalArgumentException ignored) {
                    // entrée invalide
                }
            }
        }
        var bs = y.getConfigurationSection("built");
        if (bs != null) for (String k : bs.getKeys(false)) builtSig.put(Integer.parseInt(k), bs.getString(k));
        for (PData d : players.values()) {
            int i = d.parcel;
            if (i >= 0 && (i >= owners.length || !d.uuid.equals(owners[i]))) d.parcel = -1;
        }
        for (int i = 0; i < owners.length; i++) {
            if (owners[i] == null) continue;
            PData d = players.computeIfAbsent(owners[i], PData::new);
            d.parcel = i;
            if (d.bought.isEmpty()) d.resetRun();
        }
        computeTop();
    }

    void saveData() {
        YamlConfiguration y = new YamlConfiguration();
        y.set("street-version", streetVersion);
        for (int i = 0; i < owners.length; i++) if (owners[i] != null) y.set("parcels." + i, owners[i].toString());
        for (var e : builtSig.entrySet()) y.set("built." + e.getKey(), e.getValue());
        File tmp = new File(dataFile.getPath() + ".tmp");
        try {
            getDataFolder().mkdirs();
            y.save(tmp);
            try {
                java.nio.file.Files.move(tmp.toPath(), dataFile.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                        java.nio.file.StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException e) {
                java.nio.file.Files.move(tmp.toPath(), dataFile.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            getLogger().warning("Sauvegarde de data.yml : " + e.getMessage());
        }
    }

    void saveDirty() {
        for (PData d : players.values()) if (d.dirty) d.save(getDataFolder(), getLogger());
    }

    PData data(Player p) {
        PData d = players.computeIfAbsent(p.getUniqueId(), PData::new);
        if (!p.getName().equals(d.name)) {
            d.name = p.getName();
            d.dirty = true;
        }
        return d;
    }

    PData byName(String name) {
        for (PData d : players.values()) if (d.name.equalsIgnoreCase(name)) return d;
        return null;
    }

    void computeTop() {
        List<PData> l = new ArrayList<>(players.values());
        l.removeIf(d -> d.earned <= 0);
        l.sort((a, b) -> a.gameNames.size() != b.gameNames.size() ? b.gameNames.size() - a.gameNames.size() : Double.compare(b.earned, a.earned));
        top = l.size() > 10 ? new ArrayList<>(l.subList(0, 10)) : l;
    }

    /** Revenu par seconde d'un joueur, bonus des objets cachés compris. */
    double rate(PData d) {
        return econ.rate(d.bought, d.rebirths) * d.secretMult();
    }

    /** Pack du studio (StudioPack) actif : modèles 3D au lieu des blocs de repli. */
    boolean packOn() {
        return getConfig().getBoolean("pack.enabled", false) && getConfig().getString("pack.sha1", "").trim().matches("[0-9a-fA-F]{40}");
    }

    /** Identifiant fixe du pack du studio (ajouté en entrant dans le monde, retiré en sortant, comme RefugePack). */
    static final UUID PACK_UUID = UUID.fromString("5b2e7c41-9d3a-4f6e-8a1b-2c5d0e9f3a17");
    private final Set<UUID> packed = new HashSet<>();

    void updatePack(Player p, long delay) {
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (!p.isOnline()) return;
            boolean want = packOn() && inWorld(p);
            boolean has = packed.contains(p.getUniqueId());
            if (want && !has) {
                String url = getConfig().getString("pack.url", "");
                String sha1 = getConfig().getString("pack.sha1", "").trim().toLowerCase(java.util.Locale.ROOT);
                byte[] hash = new byte[20];
                for (int i = 0; i < 20; i++) hash[i] = (byte) Integer.parseInt(sha1.substring(2 * i, 2 * i + 2), 16);
                p.addResourcePack(PACK_UUID, url, hash, null, false);
                packed.add(p.getUniqueId());
            } else if (!want && has) {
                p.removeResourcePack(PACK_UUID);
                packed.remove(p.getUniqueId());
            }
        }, delay);
    }

    /**
     * Skins des employés : les pseudos des joueurs déjà venus (et ceux de {@code employes.skins}), résolus une fois
     * côté serveur, textures comprises.
     */
    void loadSkins() {
        java.util.LinkedHashSet<String> names = new java.util.LinkedHashSet<>(getConfig().getStringList("employes.skins"));
        for (org.bukkit.OfflinePlayer op : Bukkit.getOfflinePlayers()) if (op.getName() != null) names.add(op.getName());
        List<String> l = new ArrayList<>(names);
        java.util.Collections.shuffle(l, rnd);
        int max = Math.max(0, getConfig().getInt("employes.max-skins", 40));
        for (String n : l.subList(0, Math.min(max, l.size()))) {
            ResolvableProfile.resolvableProfile().name(n).build().resolve().whenComplete((profile, error) -> {
                if (error == null && profile != null && profile.hasTextures()) skins.add(ResolvableProfile.resolvableProfile(profile));
            });
        }
    }

    /**
     * Profil d'un nouvel employé : un joueur du serveur (2 fois sur 3 s'il y en a), sinon un des 9 skins par défaut
     * du jeu (profil sans textures, choisi par le client d'après un UUID au hasard).
     */
    ResolvableProfile visitorProfile() {
        if (!skins.isEmpty() && rnd.nextInt(3) > 0) return skins.get(rnd.nextInt(skins.size()));
        return ResolvableProfile.resolvableProfile().uuid(UUID.randomUUID()).build();
    }

    BlockData blockData(String state) {
        BlockData d = blockCache.get(state);
        if (d != null || blockCache.containsKey(state)) return d;
        try {
            d = Bukkit.createBlockData(state);
        } catch (IllegalArgumentException e) {
            if (badStates.add(state)) getLogger().warning("Bloc invalide ignore (objet) : " + state);
            d = null;
        }
        blockCache.put(state, d);
        return d;
    }

    // =================================================================== monde

    static final class Empty extends ChunkGenerator {
        @Override
        public boolean shouldGenerateNoise() {
            return false;
        }

        @Override
        public boolean shouldGenerateSurface() {
            return false;
        }

        @Override
        public boolean shouldGenerateCaves() {
            return false;
        }

        @Override
        public boolean shouldGenerateDecorations() {
            return false;
        }

        @Override
        public boolean shouldGenerateMobs() {
            return false;
        }

        @Override
        public boolean shouldGenerateStructures() {
            return false;
        }
    }

    private void createWorld() {
        String name = getConfig().getString("world", "studio");
        world = Bukkit.getWorld(name);
        if (world == null) {
            world = new WorldCreator(name).generator(new Empty()).environment(World.Environment.NORMAL).generateStructures(false).createWorld();
        }
        if (world == null) {
            getLogger().severe("Impossible de creer le monde " + name);
            return;
        }
        world.setGameRule(GameRules.ADVANCE_TIME, false);
        world.setGameRule(GameRules.ADVANCE_WEATHER, false);
        world.setGameRule(GameRules.SPAWN_MOBS, false);
        world.setGameRule(GameRules.SPAWN_MONSTERS, false);
        world.setGameRule(GameRules.FALL_DAMAGE, false);
        world.setGameRule(GameRules.RANDOM_TICK_SPEED, 0);
        world.setTime(getConfig().getLong("time", 13500));
        world.setStorm(false);
        world.setSpawnLocation(spawn());
        int[] b = geo.worldBox();
        int n = 0;
        for (int cx = b[0] >> 4; cx <= b[2] >> 4; cx++) {
            for (int cz = (-Geo.EDGE - Geo.D - 2) >> 4; cz <= (Geo.EDGE + Geo.D + 2) >> 4; cz++) {
                world.setChunkForceLoaded(cx, cz, true);
                n++;
            }
        }
        getLogger().info("Monde " + name + " pret, " + n + " chunks charges en permanence (avenue et studios).");
    }

    Location spawn() {
        double[] s = Draw.spawn(geo);
        return new Location(world, s[0], s[1], s[2], (float) s[3], 0f);
    }

    Location parcelEntrance(int i) {
        return new Location(world, geo.wxd(i, 24.0, -1.5), Geo.FLOOR + 1, geo.wzd(i, 24.0, -1.5), geo.yawInto(i), 0f);
    }

    int streetSignature() {
        return Draw.VERSION * 100 + geo.parcels;
    }

    private void startup() {
        if (world == null) return;
        removeTagged();
        if (streetVersion != streetSignature()) {
            getLogger().info("Construction de l'avenue du campus (version " + streetSignature() + ")...");
            long seed = getConfig().getLong("seed", 4242);
            drawer.submit(() -> {
                long t0 = System.currentTimeMillis();
                Plan plan = new Plan();
                Draw.street(plan, geo, seed);
                Plan.Compiled c = plan.compile(null, false);
                long ms = System.currentTimeMillis() - t0;
                Bukkit.getScheduler().runTask(this, () -> {
                    getLogger().info("Avenue dessinee en " + ms + " ms (" + c.size() + " blocs).");
                    placer.add(new Placer.Job(c, () -> {
                        streetVersion = streetSignature();
                        streetReady = true;
                        plazaLabel();
                        builtSig.clear();
                        // l'avenue peut semer de la végétation sur les lots : chaque studio est reposé EN ENTIER
                        // (sans comparaison avec son plan précédent), comme la fête
                        lastPlans.clear();
                        for (int i = 0; i < geo.parcels; i++) forceFull.add(i);
                        saveData();
                        for (int i = 0; i < geo.parcels; i++) redraw(i);
                    }, "Avenue du campus"));
                });
            });
        } else {
            streetReady = true;
            plazaLabel();
            int n = 0;
            for (int i = 0; i < geo.parcels; i++) {
                if (!sig(i).equals(builtSig.get(i))) {
                    redraw(i);
                    n++;
                } else refreshParcel(i);
            }
            if (n > 0) getLogger().info(n + " studio(s) a redessiner.");
        }
        for (Player p : Bukkit.getOnlinePlayers()) {
            data(p);
            if (inWorld(p)) enter(p);
        }
    }

    /** Nom de la place centrale (Esteban, 03/12 : « Place de l'EEMI »), au-dessus de l'écran-totem. */
    void plazaLabel() {
        if (world == null) return;
        List<Entity> old = statics.remove(-1);
        if (old != null) for (Entity e : old) if (e.isValid()) e.remove();
        List<Entity> l = new ArrayList<>();
        statics.put(-1, l);
        double[] sp = Draw.spawn(geo);
        add(l, text(new Location(world, sp[0], Geo.FLOOR + 18.5, -0.5), "&b&lPLACE DE L'EEMI\n&7Campus du numérique · &f/studio", 2.2f));
    }

    // =================================================================== parcs

    PData owner(int i) {
        return i < 0 || i >= owners.length || owners[i] == null ? null : players.get(owners[i]);
    }

    List<Integer> slots(PData d) {
        if (d == null) return List.of();
        if (Econ.complete(d.bought)) return List.of(-1);
        List<Integer> av = Econ.available(d.bought);
        return av.size() > Defs.SLOTS.length ? av.subList(0, Defs.SLOTS.length) : av;
    }

    Draw.State state(int i) {
        PData d = owner(i);
        if (d == null) return new Draw.State(false, null, List.of(), false);
        boolean complete = Econ.complete(d.bought);
        return new Draw.State(true, new TreeSet<>(d.bought), complete ? List.of() : new ArrayList<>(slots(d)), complete);
    }

    String sig(int i) {
        Draw.State s = state(i);
        return Draw.VERSION + "|" + s.claimed() + "|" + (s.bought() == null ? "" : String.join(",", s.bought())) + "|" + s.slots() + "|" + s.complete();
    }

    void redraw(int i) {
        if (!streetReady || i < 0 || i >= geo.parcels) return;
        if (drawing.contains(i)) {
            redrawAgain.add(i);
            return;
        }
        drawing.add(i);
        Draw.State st = state(i);
        String sg = sig(i);
        Map<Long, String> prev = forceFull.remove(i) ? null : lastPlans.get(i);
        drawer.submit(() -> {
            Plan.Compiled c;
            try {
                Plan plan = new Plan();
                Draw.parcel(plan, geo, i, st);
                c = plan.compile(prev, true);
            } catch (RuntimeException ex) {
                getLogger().warning("Dessin du studio " + i + " : " + ex);
                ex.printStackTrace();
                Bukkit.getScheduler().runTask(this, () -> drawing.remove(i));
                return;
            }
            Plan.Compiled fc = c;
            Bukkit.getScheduler().runTask(this, () -> placer.add(new Placer.Job(fc, () -> {
                lastPlans.put(i, fc.all());
                builtSig.put(i, sg);
                drawing.remove(i);
                saveData();
                refreshParcel(i);
                restartShow(i);
                if (redrawAgain.remove(i)) redraw(i);
            }, prev == null ? "Studio " + i : null)));
        });
    }

    // =================================================================== entités

    void removeTagged() {
        if (world == null) return;
        for (Entity e : world.getEntities()) if (e.getScoreboardTags().contains(TAG)) e.remove();
    }

    private void removeAllEntities() {
        for (List<Entity> l : statics.values()) for (Entity e : l) if (e.isValid()) e.remove();
        statics.clear();
        collectorLabels.clear();
        interactions.clear();
        removeTagged();
    }

    <T extends Entity> T spawn(Location l, Class<T> cls, Consumer<T> setup) {
        spawning = true;
        try {
            T e = world.spawn(l, cls, x -> {
                x.setPersistent(false);
                x.addScoreboardTag(TAG);
                setup.accept(x);
            });
            return e.isValid() ? e : null;
        } catch (RuntimeException ex) {
            getLogger().warning("Apparition impossible : " + ex);
            return null;
        } finally {
            spawning = false;
        }
    }

    TextDisplay text(Location l, String txt, float scale) {
        return spawn(l, TextDisplay.class, t -> {
            t.text(U.c(txt));
            t.setBillboard(Display.Billboard.VERTICAL);
            t.setShadowed(true);
            t.setAlignment(TextDisplay.TextAlignment.CENTER);
            t.setBackgroundColor(Color.fromARGB(110, 0, 0, 0));
            t.setLineWidth(240);
            t.setViewRange(0.6f);
            t.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(scale, scale, scale), new AxisAngle4f()));
            t.setBrightness(new Display.Brightness(15, 15));
        });
    }

    /** Texte qui monte puis disparaît. */
    void popup(Location l, String txt, int ticks) {
        TextDisplay t = text(l, txt, 1.1f);
        if (t == null) return;
        t.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
        t.setTeleportDuration(Math.min(59, ticks));
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (t.isValid()) t.teleport(l.clone().add(0, 1.6, 0));
        }, 2L);
        Bukkit.getScheduler().runTaskLater(this, t::remove, ticks + 4L);
    }

    /** Étiquette des entités d'un studio (objets cachés, acteur). */
    String parcelTag(int i) {
        return "studio_p" + i;
    }

    Location at(int i, double u, double y, double v) {
        return new Location(world, geo.wxd(i, u, v), y, geo.wzd(i, u, v));
    }

    /** Recrée les entités fixes d'un studio : portail, borne de vente, boutons. */
    void refreshParcel(int i) {
        if (world == null) return;
        List<Entity> old = statics.remove(i);
        if (old != null) {
            for (Entity e : old) {
                interactions.remove(e.getUniqueId());
                if (e.isValid()) e.remove();
            }
        }
        collectorLabels.remove(i);
        List<Entity> l = new ArrayList<>();
        statics.put(i, l);
        PData d = owner(i);
        int y = Geo.FLOOR;
        double gu = (Defs.GATE_U1 + Defs.GATE_U2 + 1) / 2.0;
        if (d == null) {
            add(l, text(at(i, gu, y + 6.0, 0.5), "&b&lRÉCLAMER CE STUDIO\n&7Passe sous le portail pour qu'il soit à toi", 1.1f));
            return;
        }
        int games = d.gameNames.size();
        add(l, text(at(i, gu, y + 6.0, 0.5), "&b&l" + title(d) + (d.parkName.isEmpty() ? "" : "\n&7de &f" + d.name)
                + (games > 0 ? "\n&d✦ " + games + (games > 1 ? " jeux sortis" : " jeu sorti") + " &8· &f" + d.gameNames.get(games - 1) : ""), 1.1f));
        if (d.bought.contains("lancement")) add(l, text(at(i, gu, y + 8.4, 0.5), "&e&l★ Studio complet ★", 1.0f));
        if (d.bought.contains("entree")) {
            Interaction it = spawn(at(i, Defs.COLLECTOR[0] + 0.5, y + 1, Defs.COLLECTOR[1] + 0.5), Interaction.class, e -> {
                e.setInteractionWidth(1.1f);
                e.setInteractionHeight(1.2f);
                e.setResponsive(true);
            });
            if (it != null) {
                l.add(it);
                interactions.put(it.getUniqueId(), i);
            }
            TextDisplay cl = text(at(i, Defs.COLLECTOR[0] + 0.5, y + 3.0, Defs.COLLECTOR[1] + 0.5), collectorText(d), 0.8f);
            if (cl != null) {
                l.add(cl);
                collectorLabels.put(i, cl);
            }
        }
        List<Integer> sl = slots(d);
        for (int k = 0; k < sl.size() && k < Defs.SLOTS.length; k++) {
            int idx = sl.get(k);
            String txt;
            if (idx < 0) txt = "&d&lSORTIR LE JEU\n&f" + (d.nextGame.isEmpty() ? "&7(nom au hasard, &f/studio jeu <nom>&7)" : d.nextGame)
                    + "\n&7Puis tout recommencer : pixels &a×" + fmtMult(1 + econ.rebirthGain * (d.rebirths + 1));
            else {
                Defs.Purchase p = Defs.PURCHASES.get(idx);
                txt = "&f&l" + p.name() + "\n&e" + U.eur(econ.price(idx, d.rebirths)) + "\n&7" + p.desc();
            }
            add(l, text(at(i, Defs.SLOTS[k][0] + 0.5, y + 1.55, Defs.SLOTS[k][1] + 0.5), txt, 0.55f));
        }
        updateButtons(i, d);
    }

    static String fmtMult(double m) {
        return String.format(java.util.Locale.FRANCE, "%.1f", m);
    }

    private static void add(List<Entity> l, Entity e) {
        if (e != null) l.add(e);
    }

    String collectorText(PData d) {
        return "&b&lBORNE DE VENTE\n&a" + U.eur(d.pending) + "\n&7Marche sur la dalle d'or pour encaisser";
    }

    /** Couleur des boutons : vert si achetable, rouge sinon. */
    void updateButtons(int i, PData d) {
        if (world == null || d == null || drawing.contains(i)) return;
        List<Integer> sl = slots(d);
        for (int k = 0; k < sl.size() && k < Defs.SLOTS.length; k++) {
            int idx = sl.get(k);
            Material want = idx < 0 ? Material.PURPLE_CARPET : d.money >= econ.price(idx, d.rebirths) ? Material.LIME_CARPET : Material.RED_CARPET;
            Block b = world.getBlockAt(geo.wx(i, Defs.SLOTS[k][0], Defs.SLOTS[k][1]), Geo.FLOOR + 1, geo.wz(i, Defs.SLOTS[k][0], Defs.SLOTS[k][1]));
            Material m = b.getType();
            if (m != want && (m == Material.RED_CARPET || m == Material.LIME_CARPET || m == Material.PURPLE_CARPET)) b.setType(want, false);
        }
    }

    // =================================================================== objets animés et employés

    /** Studios à animer : réclamés, posés, avec un joueur à moins de {@code show-distance} blocs. */
    private Set<Integer> wantedShows() {
        Set<Integer> want = new HashSet<>();
        if (world == null || !streetReady) return want;
        double dist = getConfig().getDouble("show-distance", 80);
        double d2 = dist * dist;
        for (int i = 0; i < geo.parcels; i++) {
            if (owner(i) == null || drawing.contains(i) || !builtSig.containsKey(i)) continue;
            Location c = at(i, Geo.W / 2.0, Geo.FLOOR + 1, Geo.D / 2.0);
            for (Player p : world.getPlayers()) {
                if (p.getLocation().distanceSquared(c) < d2) {
                    want.add(i);
                    break;
                }
            }
        }
        return want;
    }

    private void updateShows() {
        Set<Integer> want = wantedShows();
        for (Integer i : new ArrayList<>(shows.keySet())) if (!want.contains(i)) stopShow(i);
        int maxShows = getConfig().getInt("max-shows", 6);
        for (int i : want) {
            if (shows.containsKey(i) || shows.size() >= maxShows) continue;
            startShow(i);
        }
    }

    void startShow(int i) {
        PData d = owner(i);
        if (d == null || world == null) return;
        Set<String> b = new TreeSet<>(d.bought);
        try {
            Show s = new Show(this, i, b, new ArrayList<>(d.gameColors), d.rebirths);
            shows.put(i, s);
            if (getConfig().getBoolean("employes.enabled", true)) staffs.put(i, new Staff(this, i, s, d));
        } catch (RuntimeException ex) {
            getLogger().warning("Animation du studio " + i + " : " + ex);
            ex.printStackTrace();
        }
    }

    void stopShow(int i) {
        Show s = shows.remove(i);
        if (s != null) s.stop();
        Staff st = staffs.remove(i);
        if (st != null) st.stop();
        nextRide.remove(i);
    }

    Show showOf(int i) {
        return shows.get(i);
    }

    void restartShow(int i) {
        if (shows.containsKey(i)) {
            stopShow(i);
            startShow(i);
        }
    }

    void stopAllShows() {
        for (Integer i : new ArrayList<>(shows.keySet())) stopShow(i);
    }

    private void everyTick() {
        serverTick++;
        if (serverTick % Show.STEP == 0) {
            for (Show s : shows.values()) {
                try {
                    s.tick(serverTick);
                } catch (RuntimeException ex) {
                    getLogger().warning("Animation du studio " + s.parcel + " : " + ex);
                }
            }
        }
        if (serverTick % 2 == 0) {
            for (Show s : shows.values()) {
                try {
                    s.seatTick(serverTick);
                } catch (RuntimeException ex) {
                    getLogger().warning("Places du studio " + s.parcel + " : " + ex);
                }
            }
            for (Staff c : staffs.values()) {
                try {
                    c.tick();
                } catch (RuntimeException ex) {
                    getLogger().warning("Employes du studio " + c.parcel + " : " + ex);
                }
            }
        }
    }

    /** « +pixels » au-dessus de chaque poste à la fin de son cycle, feux d'artifice du studio complet. */
    private void ridePopups() {
        double now = serverTick / 20.0;
        for (int i : shows.keySet()) {
            PData d = owner(i);
            if (d == null) continue;
            Map<String, Double> next = nextRide.computeIfAbsent(i, k -> new HashMap<>());
            for (Defs.Poste a : Defs.POSTES) {
                if (!d.bought.contains(a.purchase())) continue;
                double cyc = econ.cycle(d.bought, a);
                Double t = next.get(a.purchase());
                if (t == null) {
                    next.put(a.purchase(), now + rnd.nextDouble() * cyc);
                    continue;
                }
                if (now < t) continue;
                next.put(a.purchase(), t + cyc);
                double[] pp = Props.popup(a.purchase());
                double val = econ.value(d.bought, d.rebirths, a) * d.secretMult();
                if (pp != null) popup(at(i, pp[0], pp[1], pp[2]), "&b+" + U.eur(val), 30);
                d.rides++;
            }
            if (d.bought.contains("lancement") && seconds % 20 == i % 20) firework(i);
        }
    }

    // =================================================================== objets cachés

    /**
     * Découverte d'un objet caché (une seule fois par joueur) : jackpot de pixels (100 cycles du poste lié, au moins
     * 2 min de revenu), annonce à tous, 25 pièces EEMICRAFT, +10 % de pixels pour toujours.
     */
    void discover(PData d, String id) {
        discover(d, id, null);
    }

    /** Modèle 3D de chaque secret : sort de sa cachette à la découverte et sert d'icône dans le menu. */
    static String secretModel(String id) {
        return switch (id) {
            case "chandelle" -> "chandelle_allumee";
            case "renard" -> "tete_renard";
            case "canape" -> "canape_tache";
            default -> id;                                     // flacon, chatgpt
        };
    }

    static Material secretIcon(String id) {
        return switch (id) {
            case "chandelle" -> Material.CANDLE;
            case "renard" -> Material.ORANGE_DYE;
            case "flacon" -> Material.HONEY_BOTTLE;
            case "canape" -> Material.PURPLE_BED;
            default -> Material.COMPARATOR;
        };
    }

    /** Icône de menu d'un secret : le modèle du pack si le joueur l'a, sinon un objet vanilla. */
    ItemStack secretItem(String id) {
        return packOn() ? Show.modelItem(secretModel(id), -1) : new ItemStack(secretIcon(id));
    }

    /**
     * Le secret sort de sa cachette : son modèle 3D grandit, monte en tournant au-dessus de l'endroit trouvé, puis
     * disparaît (4 s), avec des étincelles. Sans le pack, seulement les étincelles.
     */
    void showSecret(Location at, String id) {
        if (at == null || at.getWorld() == null) return;
        World w = at.getWorld();
        w.spawnParticle(org.bukkit.Particle.END_ROD, at, 30, 0.3, 0.3, 0.3, 0.05);
        w.spawnParticle(org.bukkit.Particle.HAPPY_VILLAGER, at, 15, 0.5, 0.4, 0.5, 0);
        w.playSound(at, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 1.2f);
        if (!packOn()) return;
        float size = id.equals("canape") ? 0.45f : id.equals("renard") ? 0.8f : 1.1f;
        org.bukkit.entity.ItemDisplay e = spawn(at, org.bukkit.entity.ItemDisplay.class, d -> {
            d.setItemStack(Show.modelItem(secretModel(id), -1));
            d.setBrightness(new Display.Brightness(15, 15));
            d.setTeleportDuration(3);
            d.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(0.05f), new AxisAngle4f()));
        });
        if (e == null) return;
        Location base = at.clone();
        int[] t = {0};
        Bukkit.getScheduler().runTaskTimer(this, task -> {
            t[0] += 3;
            if (!e.isValid() || t[0] > 80) {
                e.remove();
                task.cancel();
                if (base.getWorld() != null) base.getWorld().spawnParticle(org.bukkit.Particle.END_ROD, base.clone().add(0, 0.9, 0), 20, 0.2, 0.2, 0.2, 0.08);
                return;
            }
            float grow = Math.min(1f, t[0] / 12f) * (t[0] > 68 ? Math.max(0.05f, (80 - t[0]) / 12f) : 1f);
            float s2 = size * Math.max(0.05f, grow);
            e.setInterpolationDelay(0);
            e.setInterpolationDuration(3);
            e.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f((float) Math.toRadians(t[0] * 9), 0, 1, 0),
                    new Vector3f(s2), new AxisAngle4f()));
            e.teleport(base.clone().add(0, Math.min(0.9, t[0] * 0.02), 0));
            if (t[0] % 9 == 0) base.getWorld().spawnParticle(org.bukkit.Particle.END_ROD, e.getLocation(), 3, 0.25, 0.25, 0.25, 0.01);
        }, 1L, 3L);
    }

    /** Juste au-dessus d'une entité (point caché, acteur, streamer, Anass). */
    static Location above(Entity en) {
        var bb = en.getBoundingBox();
        return new Location(en.getWorld(), bb.getCenterX(), bb.getMaxY() + 0.5, bb.getCenterZ());
    }

    void discover(PData d, String id, Location at) {
        Defs.Secret sc = Defs.secret(id);
        if (sc == null || !d.secrets.add(id)) return;
        showSecret(at, id);
        Defs.Poste po = Defs.poste(sc.poste());
        double jackpot = po == null ? 0 : econ.value(d.bought, d.rebirths, po) * getConfig().getDouble("secrets.jackpot-cycles", 100);
        double gain = Math.max(jackpot, rate(d) * 120);
        d.pending += gain;
        d.earned += gain;
        d.dirty = true;
        Player p = Bukkit.getPlayer(d.uuid);
        if (p != null) {
            p.showTitle(U.title("&d&lSECRET !", "&f" + sc.name()));
            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
            for (String line : U.wrap("&d", sc.line(), 50)) U.msg(p, line);
            U.msg(p, "&a+" + U.eur(gain) + " &7à la borne de vente.");
        }
        for (Player o : Bukkit.getOnlinePlayers()) U.msg(o, "&f" + d.name + " &7a découvert un secret du studio : &d&l" + sc.name() + " &7!");
        int coins = getConfig().getInt("secrets.coins", 25);
        if (coins > 0) eemi("eemi give " + d.name + " coins " + coins);
        if (p != null) U.msg(p, "&aBonus pour toujours : &f+" + Math.round(Defs.SECRET_BONUS * 100) + " % &ade pixels (" + d.secrets.size() + "/" + Defs.SECRETS.size() + " secrets).");
        d.save(getDataFolder(), getLogger());
    }

    private final Map<UUID, long[]> anassClicks = new HashMap<>();
    private final Map<UUID, Integer> frigoOpens = new HashMap<>();

    void firework(int i) {
        double u = 4 + rnd.nextDouble() * 40, v = 8 + rnd.nextDouble() * 36;
        Location l = at(i, u, Geo.FLOOR + 2, v);
        Color[] cs = {Color.RED, Color.YELLOW, Color.AQUA, Color.FUCHSIA, Color.LIME, Color.ORANGE, Color.WHITE};
        spawn(l, Firework.class, f -> {
            FireworkMeta m = f.getFireworkMeta();
            m.addEffect(FireworkEffect.builder().with(FireworkEffect.Type.values()[rnd.nextInt(FireworkEffect.Type.values().length)])
                    .withColor(cs[rnd.nextInt(cs.length)], cs[rnd.nextInt(cs.length)]).withFade(cs[rnd.nextInt(cs.length)])
                    .trail(rnd.nextBoolean()).flicker(rnd.nextBoolean()).build());
            m.setPower(1 + rnd.nextInt(2));
            f.setFireworkMeta(m);
        });
    }

    // =================================================================== boucles

    private void secondTick() {
        seconds++;
        long now = System.currentTimeMillis();
        int playMin = Math.max(1, getConfig().getInt("rewards.play-minutes", 30));
        for (Player p : Bukkit.getOnlinePlayers()) {
            boolean in = inWorld(p);
            PData d = in ? data(p) : players.get(p.getUniqueId());
            if (d == null) continue;
            if (d.parcel >= 0) {
                // propriétaire connecté (dans le monde ou ailleurs) : revenu plein
                double r = rate(d);
                d.pending += r;
                d.earned += r;
                d.dirty = true;
                if (seconds % 30 == 0) d.lastSeen = now;
                milestones(p, d);
                updateButtons(d.parcel, d);
                TextDisplay cl = collectorLabels.get(d.parcel);
                if (cl != null && cl.isValid()) cl.text(U.c(collectorText(d)));
            }
            if (in) {
                d.presence++;
                if (d.presence >= playMin * 60L) {
                    d.presence = 0;
                    eemi("eemi reward " + p.getName() + " studio play");
                }
                if (d.parcel >= 0) {
                    p.sendActionBar(U.c("&b" + U.eur(d.money) + " &8| &7borne &a" + U.eur(d.pending) + " &8| &7" + U.eur(rate(d)) + "/s"));
                }
            }
        }
        if (seconds % 2 == 0) updateShows();
        ridePopups();
        if (seconds % 15 == 0) {
            double ch = getConfig().getDouble("secrets.renard-chance", 0.2);
            int sec = Math.max(10, getConfig().getInt("secrets.renard-seconds", 40));
            for (Staff st : staffs.values()) st.maybeFox(ch, sec);
        }
        if (seconds % 60 == 0) for (Staff st : staffs.values()) st.updateCandle();
    }

    void milestones(Player p, PData d) {
        List<Integer> ms = getConfig().getIntegerList("rewards.milestones-coins");
        List<Double> th = getConfig().getDoubleList("rewards.milestones-earned");
        for (int k = 0; k < th.size() && k < ms.size(); k++) {
            if (d.earned >= th.get(k) && !d.milestones.contains(k)) {
                d.milestones.add(k);
                d.dirty = true;
                eemi("eemi give " + p.getName() + " coins " + ms.get(k));
                U.msg(p, "&aPalier atteint : &f" + U.eur(th.get(k)) + " &agagnés au total ! &e+" + ms.get(k) + " pièces EEMICRAFT.");
            }
        }
    }

    void eemi(String cmd) {
        if (getServer().getPluginManager().getPlugin("EemiCore") != null) Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
    }

    void sendStatus() {
        if (world == null) return;
        eemi("eemi status studio playing 0 " + world.getPlayers().size() + " " + geo.parcels);
    }

    boolean inWorld(Player p) {
        return world != null && p.getWorld().equals(world);
    }

    // =================================================================== règles du jeu

    void claim(Player p, int i) {
        PData d = data(p);
        if (d.parcel >= 0 || owners[i] != null) return;
        owners[i] = p.getUniqueId();
        d.parcel = i;
        if (d.bought.isEmpty()) d.resetRun();
        d.lastSeen = System.currentTimeMillis();
        d.dirty = true;
        d.save(getDataFolder(), getLogger());
        saveData();
        redraw(i);
        refreshParcel(i);
        p.showTitle(U.title("&b&lStudio à toi", "&7Marche sur les boutons pour construire"));
        p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.2f);
        U.msg(p, "&aCe studio est à toi ! &7Tout commence dans un garage : les postes codent et rapportent des pixels. Encaisse sur la &6dalle d'or &7de la borne de vente, puis marche sur les &aboutons verts &7pour agrandir le studio.");
        U.msg(p, "&7Donne-lui un nom avec &f/studio nom <nom>&7 (sinon : &bStudio de " + p.getName() + "&7).");
    }

    void buy(Player p, PData d, int idx) {
        if (!Econ.available(d.bought).contains(idx)) return;
        long price = econ.price(idx, d.rebirths);
        Defs.Purchase pu = Defs.PURCHASES.get(idx);
        if (d.money < price) {
            if (cooldown(p, 2000)) U.msg(p, "&c" + pu.name() + " coûte &e" + U.eur(price) + "&c : il te manque &e" + U.eur(price - d.money) + "&c. Encaisse à la borne de vente !");
            return;
        }
        d.money -= price;
        d.bought.add(pu.id());
        d.dirty = true;
        d.save(getDataFolder(), getLogger());
        redraw(d.parcel);
        refreshParcel(d.parcel);
        p.showTitle(U.title("&a&lConstruit !", "&f" + pu.name()));
        p.playSound(p.getLocation(), Sound.BLOCK_ANVIL_USE, 0.6f, 1.4f);
        if (Econ.complete(d.bought)) {
            U.msg(p, "&b&lTon studio est complet ! &7Un bouton &dSORTIR LE JEU &7est apparu. Donne un nom au jeu avec &f/studio jeu <nom>&7.");
            for (Player o : Bukkit.getOnlinePlayers()) U.msg(o, "&f" + d.name + " &7a terminé son studio : &b" + title(d) + " &7!");
        }
    }

    void collect(Player p, PData d) {
        if (d.pending < 0.5) return;
        double v = Math.floor(d.pending);
        d.money += v;
        d.pending -= v;
        d.dirty = true;
        p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.3f);
        p.sendActionBar(U.c("&a+" + U.eur(v) + " &7encaissés"));
        updateButtons(d.parcel, d);
        TextDisplay cl = collectorLabels.get(d.parcel);
        if (cl != null && cl.isValid()) cl.text(U.c(collectorText(d)));
    }

    /** Jaquettes des jeux sortis. */
    static final int[] GAME_COLORS = {0x35E0FF, 0xFF3FD0, 0x7DFF6A, 0xFFD23F, 0x8A5CFF, 0xFF8A2A, 0xE0303A, 0x2B6BFF};

    /** Renaissance = sortir le jeu : il rejoint le mur des jeux du hall, le studio repart du garage. */
    void rebirth(Player p, PData d) {
        if (!Econ.complete(d.bought)) return;
        String game = d.nextGame.isEmpty() ? randomGame(d) : d.nextGame;
        d.gameNames.add(game);
        d.gameColors.add(GAME_COLORS[rnd.nextInt(GAME_COLORS.length)]);
        d.nextGame = "";
        d.rebirths++;
        d.rebirthAt = System.currentTimeMillis();
        d.resetRun();
        d.dirty = true;
        d.save(getDataFolder(), getLogger());
        redraw(d.parcel);
        refreshParcel(d.parcel);
        p.showTitle(U.title("&d&lJeu sorti !", "&f" + game));
        p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 0.8f);
        U.msg(p, "&7Ton studio repart du garage, avec des pixels &a×" + fmtMult(1 + econ.rebirthGain * d.rebirths) + " &7pour toujours. La boîte de &f" + game + " &7est sur le mur du hall.");
        for (Player o : Bukkit.getOnlinePlayers()) U.msg(o, "&f" + d.name + " &7sort un nouveau jeu : &d&l" + game + " &7(" + d.gameNames.size() + "e jeu du studio) !");
        eemi("eemi reward " + p.getName() + " studio win");
        int coins = Math.max(0, getConfig().getInt("renaissance.coins", 250));
        int xp = Math.max(0, getConfig().getInt("renaissance.xp", 300));
        if (coins > 0) eemi("eemi give " + p.getName() + " coins " + coins);
        if (xp > 0) eemi("eemi give " + p.getName() + " xp " + xp);
        if (coins > 0 || xp > 0) {
            String parts = (coins > 0 ? "&e+" + coins + " pièces" : "") + (coins > 0 && xp > 0 ? " &7et " : "") + (xp > 0 ? "&b+" + xp + " xp" : "");
            U.msg(p, "&7Récompense de sortie : " + parts + " &7!");
        }
    }

    /** Titre au hasard pour un jeu sans nom (jamais deux fois le même pour un joueur : numéro de suite sinon). */
    String randomGame(PData d) {
        String base = Defs.GAME_TITLES[rnd.nextInt(Defs.GAME_TITLES.length)];
        String g = base;
        for (int k = 2; d.gameNames.contains(g); k++) g = base + " " + k;
        return g;
    }

    boolean cooldown(Player p, long ms) {
        long now = System.currentTimeMillis();
        Long l = msgCooldown.get(p.getUniqueId());
        if (l != null && now - l < ms) return false;
        msgCooldown.put(p.getUniqueId(), now);
        return true;
    }

    /** Pas du joueur sur une case du monde du studio. */
    void step(Player p, int x, int y, int z) {
        if (y != Geo.FLOOR + 1) return;
        int i = geo.parcelAt(x, z);
        if (i < 0) return;
        int[] uv = geo.local(i, x, z);
        int u = uv[0], v = uv[1];
        PData o = owner(i);
        if (o == null) {
            if (v <= 1 && u >= Defs.GATE_U1 && u <= Defs.GATE_U2) {
                PData d = data(p);
                if (d.parcel >= 0) {
                    if (cooldown(p, 5000)) U.msg(p, "&7Tu as déjà un studio (&f/studio&7).");
                } else claim(p, i);
            }
            return;
        }
        if (!o.uuid.equals(p.getUniqueId())) return; // visiteur : rien à acheter ni encaisser
        if (u == Defs.COLLECTOR[0] && v == Defs.COLLECTOR[1] && o.bought.contains("entree")) {
            collect(p, o);
            return;
        }
        List<Integer> sl = slots(o);
        for (int k = 0; k < sl.size() && k < Defs.SLOTS.length; k++) {
            if (Defs.SLOTS[k][0] != u || Defs.SLOTS[k][1] != v) continue;
            if (sl.get(k) < 0) openRebirth(p, o);
            else buy(p, o, sl.get(k));
            return;
        }
    }

    // =================================================================== entrée / sortie

    void enter(Player p) {
        updatePack(p, getConfig().getLong("pack.delay-ticks", 20));
        if (!(p.isOp() && p.getGameMode() == GameMode.CREATIVE)) p.setGameMode(GameMode.ADVENTURE);
        p.setFoodLevel(20);
        PData d = data(p);
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (!p.isOnline() || !inWorld(p)) return;
            giveKit(p);
        }, 5L);
        if (d.parcel < 0 && freeParcels() == 0) U.msg(p, "&7Tous les studios sont pris pour l'instant : tu peux visiter ceux des autres (&f/studio visiter&7).");
        else if (d.parcel < 0) U.msg(p, "&7Bienvenue sur le Campus du numérique ! Passe sous un portail &a« Réclamer ce studio » &7pour avoir le tien.");
        sendStatusLater();
    }

    int freeParcels() {
        int n = 0;
        for (UUID u : owners) if (u == null) n++;
        return n;
    }

    void sendStatusLater() {
        Bukkit.getScheduler().runTaskLater(this, this::sendStatus, 5L);
    }

    boolean isKit(ItemStack it) {
        if (it == null || !it.hasItemMeta()) return false;
        return it.getItemMeta().getPersistentDataContainer().has(kitKey, PersistentDataType.STRING);
    }

    void giveKit(Player p) {
        ItemStack[] c = p.getInventory().getContents();
        for (int k = 0; k < c.length; k++) if (isKit(c[k])) p.getInventory().setItem(k, null);
        put(p, 8, kit(Material.NETHER_STAR, "&b&lMenu du studio &7(clic droit)", "menu"));
        put(p, 7, kit(Material.BOOK, "&d&lDossiers secrets du studio &7(clic droit)", "objets"));
    }

    private void put(Player p, int slot, ItemStack kit) {
        var inv = p.getInventory();
        ItemStack cur = inv.getItem(slot);
        if (cur != null && !cur.getType().isAir() && !isKit(cur)) {
            int free = inv.firstEmpty();
            if (free < 0 || free == slot) return;
            inv.setItem(free, cur);
        }
        inv.setItem(slot, kit);
    }

    ItemStack kit(Material m, String name, String id) {
        ItemStack it = U.item(m, name, List.of("&7Objet du Tycoon studio"), false);
        ItemMeta meta = it.getItemMeta();
        meta.getPersistentDataContainer().set(kitKey, PersistentDataType.STRING, id);
        it.setItemMeta(meta);
        return it;
    }

    void goLobby(Player p) {
        p.closeInventory();
        if (!p.performCommand(getConfig().getString("lobby-command", "lobby"))) p.teleport(Bukkit.getWorlds().get(0).getSpawnLocation());
    }

    /** Les 3 tycoons, dans l'ordre du menu « Changer de tycoon » (même liste dans EemiResto, EemiFete, EemiStudio). */
    static final String[][] TYCOONS = {
        {"resto", "CAKE", "&6Tycoon resto", "&7Ton restaurant : plats, tapis, renaissances"},
        {"fete", "FIREWORK_ROCKET", "&dTycoon fête foraine", "&7Ton parc : manèges, stands, tickets"},
        {"studio", "COMMAND_BLOCK", "&bTycoon studio", "&7Ton studio : postes, jeux sortis, pixels"}};
    static final String HERE_TYCOON = "studio";

    /** Menu « Changer de tycoon » : les 3 tycoons, celui où l'on est marqué « Tu y es ». */
    void openTycoons(Player p) {
        U.Gui g = new U.Gui(27, "&8Changer de tycoon");
        int[] sl = {11, 13, 15};
        for (int k = 0; k < TYCOONS.length; k++) {
            String[] t = TYCOONS[k];
            Material m = Material.valueOf(t[1]);
            if (t[0].equals(HERE_TYCOON)) g.set(sl[k], U.item(m, t[2], List.of(t[3], "", "&aTu y es déjà"), true), null);
            else g.set(sl[k], U.item(m, t[2], List.of(t[3], "", "&eClic : y aller", "&8(retour au lobby puis départ)"), false), c -> switchTycoon(p, t[0]));
        }
        g.set(22, U.item(Material.ARROW, "&7Retour", List.of(), false), c -> openMain(p));
        p.openInventory(g.inv);
    }

    /** Passe à un autre tycoon : retour au lobby (on ne rejoint un tycoon que depuis le lobby), puis {@code eemi join} (groupe, maintenance, bêta). */
    void switchTycoon(Player p, String game) {
        goLobby(p);
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (p.isOnline() && !inWorld(p)) p.performCommand("eemi join " + game);
        }, 20L);
    }

    boolean canJoinFrom(Player p) {
        if (inWorld(p) || p.hasPermission("eemistudio.admin")) return true;
        List<String> from = getConfig().getStringList("join-from");
        return from.isEmpty() || from.contains(p.getWorld().getName());
    }

    void goHome(Player p) {
        if (world == null) {
            U.msg(p, "&cLe campus est fermé.");
            return;
        }
        if (!canJoinFrom(p)) {
            U.msg(p, "&cOn va au campus depuis le lobby (&f/lobby&c).");
            return;
        }
        PData d = data(p);
        p.teleport(d.parcel >= 0 ? parcelEntrance(d.parcel) : spawn());
    }

    void offlineIncome(Player p, PData d) {
        long now = System.currentTimeMillis();
        if (d.parcel < 0 || d.lastSeen <= 0) {
            d.lastSeen = now;
            return;
        }
        long el = (now - d.lastSeen) / 1000L;
        d.lastSeen = now;
        d.dirty = true;
        if (el < 60) return;
        double cap = getConfig().getDouble("offline.max-hours", 6) * 3600;
        double gain = rate(d) * getConfig().getDouble("offline.factor", 0.4) * Math.min(el, cap);
        if (gain < 1) return;
        d.pending += gain;
        d.earned += gain;
        U.msg(p, "&7Pendant ton absence, ton studio a gagné &a" + U.eur(gain) + " &7(à la borne de vente, &f/studio&7).");
    }

    // =================================================================== menus

    void openMain(Player p) {
        PData d = data(p);
        U.Gui g = new U.Gui(27, "&8Tycoon studio de jeux vidéo");
        int n = 0;
        for (Defs.Purchase pu : Defs.PURCHASES) if (d.bought.contains(pu.id())) n++;
        List<String> lore = new ArrayList<>();
        if (d.parcel < 0) lore.add("&7Pas encore de studio : passe sous un portail « Réclamer ».");
        else {
            lore.add("&7Pixels : &b" + U.eur(d.money));
            lore.add("&7À la borne : &a" + U.eur(d.pending));
            lore.add("&7Revenu : &f" + U.eur(rate(d)) + "/s");
            lore.add("&7Construit : &f" + n + "/" + Defs.PURCHASES.size());
            lore.add("&7Jeux sortis : &d" + d.gameNames.size() + " &7(pixels ×" + fmtMult(1 + econ.rebirthGain * d.rebirths) + ")");
            if (!d.gameNames.isEmpty()) lore.add("&7Dernier jeu : &f" + d.gameNames.get(d.gameNames.size() - 1));
            lore.add("&7Prochain jeu : &f" + (d.nextGame.isEmpty() ? "au hasard (/studio jeu <nom>)" : d.nextGame));
            lore.add("&7Cycles de production : &f" + U.fmt(d.rides));
            lore.add("&7Secrets : &d" + d.secrets.size() + "/" + Defs.SECRETS.size() + " &7(pixels ×" + fmtMult(d.secretMult()) + ")");
        }
        g.set(10, U.item(Material.COMMAND_BLOCK, "&b&lMon studio", lore, false), null);
        g.set(11, U.item(Material.OAK_DOOR, "&eAller à mon studio", List.of("&7Ou à la place de l'EEMI si tu n'en as pas."), false), c -> goHome(p));
        g.set(12, U.item(Material.BOOK, "&d&lDossiers secrets du studio", List.of("&7" + Defs.SECRETS.size() + " secrets cachés dans le studio", "&7+10 % de pixels pour chacun trouvé"), false), c -> openSecrets(p));
        g.set(13, U.item(Material.SPYGLASS, "&bVisiter un studio", List.of("&7Va voir ce que font les autres"), false), c -> openVisit(p));
        g.set(14, U.item(Material.ENDER_PEARL, "&eChanger de tycoon", List.of("&7Resto, fête foraine ou studio", "&7Choisis où aller"), false), c -> openTycoons(p));
        g.set(15, U.item(Material.GOLD_INGOT, "&6Classement", List.of("&7Les studios qui ont sorti le plus de jeux"), false), c -> openTop(p));
        g.set(16, U.item(Material.RED_BED, "&cRetour au lobby", List.of(), false), c -> goLobby(p));
        p.openInventory(g.inv);
    }

    void openSecrets(Player p) {
        PData d = data(p);
        U.Gui g = new U.Gui(27, "&8Dossiers secrets du studio");
        int[] sl = {11, 12, 13, 14, 15};
        for (int k = 0; k < Defs.SECRETS.size() && k < sl.length; k++) {
            Defs.Secret sc = Defs.SECRETS.get(k);
            if (d.secrets.contains(sc.id())) {
                g.set(sl[k], U.item(secretItem(sc.id()), "&d&l" + sc.name(), lore(List.of("&aTrouvé !"), U.wrap("&f", sc.line(), 34), List.of("", "&7+10 % de pixels pour toujours")), true), null);
            } else {
                g.set(sl[k], U.item(packOn() ? Show.modelItem("dossier", -1) : new ItemStack(Material.GRAY_DYE), "&5&l???", lore(List.of("&7Dossier classé secret", "&8Indice :"), U.wrap("&7", sc.hint(), 34)), false), null);
            }
        }
        g.set(22, U.item(Material.ARROW, "&eRetour", List.of(), false), c -> openMain(p));
        p.openInventory(g.inv);
    }

    @SafeVarargs
    static List<String> lore(List<String>... parts) {
        List<String> l = new ArrayList<>();
        for (List<String> part : parts) l.addAll(part);
        return l;
    }

    void openVisit(Player p) {
        U.Gui g = new U.Gui(54, "&8Visiter un studio");
        int s = 0;
        for (int i = 0; i < owners.length && s < 45; i++) {
            PData d = owner(i);
            if (d == null) continue;
            int fi = i;
            ItemStack h = U.item(Material.PLAYER_HEAD, "&b" + title(d), List.of("&7Directeur : &f" + d.name, "&7Construit : &f" + d.bought.size() + "/" + Defs.PURCHASES.size(),
                    "&7Jeux sortis : &d" + d.gameNames.size(), "&7Pixels gagnés : &a" + U.eur(d.earned)), false);
            if (h.getItemMeta() instanceof SkullMeta sm) {
                sm.setOwningPlayer(Bukkit.getOfflinePlayer(d.uuid));
                h.setItemMeta(sm);
            }
            g.set(s++, h, c -> {
                if (!canJoinFrom(p)) {
                    U.msg(p, "&cOn va au campus depuis le lobby.");
                    return;
                }
                p.closeInventory();
                p.teleport(parcelEntrance(fi));
            });
        }
        g.set(49, U.item(Material.ARROW, "&eRetour", List.of(), false), c -> openMain(p));
        p.openInventory(g.inv);
    }

    void openTop(Player p) {
        U.Gui g = new U.Gui(27, "&8Classement des studios");
        computeTop();
        int[] sl = {4, 12, 13, 14, 20, 21, 22, 23, 24, 11};
        for (int k = 0; k < top.size() && k < sl.length; k++) {
            PData d = top.get(k);
            ItemStack h = U.item(Material.PLAYER_HEAD, (k == 0 ? "&6&l" : "&e") + (k + 1) + ". " + title(d),
                    List.of("&7Directeur : &f" + d.name, "&7Jeux sortis : &d" + d.gameNames.size(), "&7Pixels gagnés : &a" + U.eur(d.earned)), k == 0);
            if (h.getItemMeta() instanceof SkullMeta sm) {
                sm.setOwningPlayer(Bukkit.getOfflinePlayer(d.uuid));
                h.setItemMeta(sm);
            }
            g.set(sl[k], h, null);
        }
        g.set(18, U.item(Material.ARROW, "&eRetour", List.of(), false), c -> openMain(p));
        p.openInventory(g.inv);
    }

    void openRebirth(Player p, PData d) {
        if (!cooldown(p, 1500)) return;
        U.Gui g = new U.Gui(27, "&8Sortir le jeu ?");
        String game = d.nextGame.isEmpty() ? "un titre au hasard" : d.nextGame;
        g.set(11, U.item(Material.LIME_CONCRETE, "&a&lSortir le jeu", List.of("&7Nom : &f" + game, "&7(change-le avec &f/studio jeu <nom>&7)",
                "&7Le studio repart du garage (pixels et achats).", "&7Pixels ×" + fmtMult(1 + econ.rebirthGain * (d.rebirths + 1)) + " pour toujours."), true), c -> {
            p.closeInventory();
            rebirth(p, d);
        });
        g.set(15, U.item(Material.RED_CONCRETE, "&cPas maintenant", List.of(), false), c -> p.closeInventory());
        p.openInventory(g.inv);
    }

    // =================================================================== événements

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (world == null || !e.getTo().getWorld().equals(world)) return;
        if (e.getTo().getY() < Geo.FLOOR - 14) {
            Player p = e.getPlayer();
            PData d = data(p);
            p.teleport(d.parcel >= 0 ? parcelEntrance(d.parcel) : spawn());
            return;
        }
        if (e.getFrom().getBlockX() == e.getTo().getBlockX() && e.getFrom().getBlockY() == e.getTo().getBlockY()
                && e.getFrom().getBlockZ() == e.getTo().getBlockZ()) return;
        try {
            step(e.getPlayer(), e.getTo().getBlockX(), e.getTo().getBlockY(), e.getTo().getBlockZ());
        } catch (RuntimeException ex) {
            getLogger().warning("Pas de " + e.getPlayer().getName() + " : " + ex);
        }
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent e) {
        Player p = e.getPlayer();
        if (world == null) return;
        if (e.getFrom().equals(world)) leaveSeat(p);
        if (e.getFrom().equals(world)) {
            sendStatusLater();
            updatePack(p, 1L);
        }
        if (inWorld(p)) enter(p);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        PData d = players.get(p.getUniqueId());
        if (d != null) offlineIncome(p, data(p));
        if (inWorld(p)) Bukkit.getScheduler().runTaskLater(this, () -> {
            if (p.isOnline() && inWorld(p)) enter(p);
        }, 10L);
    }

    /** Le joueur quitte sa place (déconnexion, changement de monde). */
    void leaveSeat(Player p) {
        for (Show s : shows.values()) {
            Show.Seat seat = s.seatOf(p);
            if (seat != null) {
                seat.rider = null;
                if (seat.carrier != null) {
                    seat.carrier.eject();
                    seat.carrier.remove();
                    seat.carrier = null;
                }
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        leaveSeat(p);
        PData d = players.get(p.getUniqueId());
        if (d != null) {
            d.lastSeen = System.currentTimeMillis();
            d.save(getDataFolder(), getLogger());
        }
        msgCooldown.remove(p.getUniqueId());
        packed.remove(p.getUniqueId());
        anassClicks.remove(p.getUniqueId());
        frigoOpens.remove(p.getUniqueId());
        sendStatusLater();
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onSpawn(EntitySpawnEvent e) {
        if (spawning && world != null && e.getEntity().getWorld().equals(world)) e.setCancelled(false);
    }

    @EventHandler
    public void onUnload(EntitiesUnloadEvent e) {
        if (world == null || !e.getWorld().equals(world)) return;
        for (Entity en : e.getEntities()) if (en.getScoreboardTags().contains(TAG)) en.remove();
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onInteractEntity(PlayerInteractEntityEvent e) {
        if (world == null || !e.getRightClicked().getWorld().equals(world)) return;
        if (e.getRightClicked().getScoreboardTags().contains(TAG)) e.setCancelled(true);
        if (e.getHand() == EquipmentSlot.HAND && clickEgg(e.getPlayer(), e.getRightClicked())) return;
        if (e.getHand() == EquipmentSlot.HAND && clickBoard(e.getPlayer(), e.getRightClicked())) return;
        Integer i = interactions.get(e.getRightClicked().getUniqueId());
        if (i == null || e.getHand() != EquipmentSlot.HAND) return;
        PData o = owner(i);
        if (o != null && o.uuid.equals(e.getPlayer().getUniqueId())) collect(e.getPlayer(), o);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onAttackEntity(PrePlayerAttackEntityEvent e) {
        if (world == null || !e.getAttacked().getWorld().equals(world)) return;
        if (!e.getAttacked().getScoreboardTags().contains(TAG)) return;
        e.setCancelled(true);
        if (clickEgg(e.getPlayer(), e.getAttacked())) return;
        if (clickBoard(e.getPlayer(), e.getAttacked())) return;
        Integer i = interactions.get(e.getAttacked().getUniqueId());
        PData o = i == null ? null : owner(i);
        if (o != null && o.uuid.equals(e.getPlayer().getUniqueId())) collect(e.getPlayer(), o);
    }

    /** Clic sur le panneau « Monter » d'un manège : le joueur s'assoit à une place libre. */
    boolean clickBoard(Player p, Entity en) {
        for (Show s : shows.values()) {
            Ride r = s.boards.get(en.getUniqueId());
            if (r == null) continue;
            if (p.isInsideVehicle()) return true;
            if (!cooldown(p, 800)) return true;
            if (s.board(r, p)) {
                p.sendActionBar(U.c("&aBon tour ! &7Accroupis-toi pour descendre."));
                p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.8f, 1.4f);
            } else U.msg(p, "&7Ce manège est complet, attends le prochain tour !");
            return true;
        }
        return false;
    }

    /** Descente d'un manège (accroupi) : la place est libérée, retour au point d'embarquement. */
    @EventHandler
    public void onDismount(org.bukkit.event.entity.EntityDismountEvent e) {
        if (!e.getDismounted().getScoreboardTags().contains("studio_siege")) return;
        Entity who = e.getEntity();
        Bukkit.getScheduler().runTask(this, () -> {
            for (Show s : shows.values()) {
                Show.Seat seat = s.seatOf(who);
                if (seat != null) {
                    s.unboard(seat);
                    return;
                }
            }
            e.getDismounted().remove();
        });
    }

    /** Clic sur un point d'objet caché, sur l'acteur de motion capture ou sur Anass. */
    boolean clickEgg(Player p, Entity en) {
        Set<String> tags = en.getScoreboardTags();
        String egg = null;
        for (String tg : tags) if (tg.startsWith(Staff.EGG)) egg = tg.substring(Staff.EGG.length());
        if (tags.contains("studio_acteur")) egg = "renard";
        if (tags.contains("studio_anass")) egg = "chatgpt";
        if (tags.contains("studio_streamer")) egg = "canape";
        if (egg == null) return false;
        int i = -1;
        for (String tg : tags) {
            if (!tg.startsWith("studio_p")) continue;
            try {
                i = Integer.parseInt(tg.substring(8));
            } catch (NumberFormatException ignored) {
                // autre étiquette
            }
        }
        if (i < 0) i = geo.parcelAt(en.getLocation().getBlockX(), en.getLocation().getBlockZ());
        PData o = owner(i);
        if (o == null || !o.uuid.equals(p.getUniqueId())) {
            if (cooldown(p, 3000)) U.msg(p, "&7Ce n'est pas ton studio : demande à son directeur de chercher !");
            return true;
        }
        if (o.secrets.contains(egg)) {
            if (cooldown(p, 3000)) p.sendActionBar(U.c("&7Tu connais déjà ce secret."));
            return true;
        }
        Staff st = staffs.get(i);
        switch (egg) {
            case "renard" -> {
                if (st != null && st.foxOn()) {
                    en.getWorld().playSound(en.getLocation(), Sound.ENTITY_FOX_AMBIENT, 1f, 1.2f);
                    discover(o, "renard", above(en));
                } else if (cooldown(p, 3000)) p.sendActionBar(U.c("&7L'acteur répète une scène de combat. Il a l'air d'attendre quelque chose…"));
            }
            case "chatgpt" -> {
                long now = System.currentTimeMillis();
                long[] k = anassClicks.computeIfAbsent(p.getUniqueId(), x -> new long[]{0, now});
                if (now - k[1] > 10000) {
                    k[0] = 0;
                    k[1] = now;
                }
                k[0]++;
                p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 0.6f, 1.6f);
                if (k[0] < 3) {
                    p.sendActionBar(U.c(k[0] == 1 ? "&7Anass tape très vite…" : "&7Anass cache son écran avec sa main."));
                    return true;
                }
                anassClicks.remove(p.getUniqueId());
                discover(o, "chatgpt", above(en));
            }
            case "flacon" -> {
                if (!cooldown(p, 1500)) return true;
                p.playSound(p.getLocation(), Sound.BLOCK_IRON_DOOR_OPEN, 0.5f, 1.8f);
                // chance à chaque ouverture, et flacon garanti à la n-ième (sinon on croit que ça ne marche pas)
                int n = frigoOpens.merge(p.getUniqueId(), 1, Integer::sum);
                if (n >= getConfig().getInt("secrets.flacon-max", 5)
                        || rnd.nextDouble() < getConfig().getDouble("secrets.flacon-chance", 0.15)) {
                    frigoOpens.remove(p.getUniqueId());
                    discover(o, "flacon", above(en));
                } else p.sendActionBar(U.c(switch (n) {
                    case 1 -> "&7Des yaourts, du jus d'orange, une pizza froide… rien d'intéressant.";
                    case 2 -> "&7Tu pousses les yaourts. Il y a quelque chose au fond…";
                    case 3 -> "&7Un pot de cornichons. Derrière, un truc brun qui dépasse…";
                    default -> "&7Encore un effort, c'est tout au fond du frigo…";
                }));
            }
            case "canape" -> {
                if (o.rebirths >= 1) discover(o, "canape", above(en));
                else if (cooldown(p, 3000)) p.sendActionBar(U.c("&7Un canapé tout propre… pour l'instant. Reviens après la sortie de ton premier jeu."));
            }
            case "chandelle" -> {
                if (st != null && st.candleLit()) discover(o, "chandelle", above(en));
                else if (cooldown(p, 3000)) p.sendActionBar(U.c("&7Une chandelle éteinte. Elle attend peut-être un soir particulier."));
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    private boolean builder(Player p) {
        return p.isOp() && p.getGameMode() == GameMode.CREATIVE;
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        if (world == null || !inWorld(p)) return;
        ItemStack it = e.getItem();
        if (isKit(it) && (e.getAction() == Action.RIGHT_CLICK_AIR || e.getAction() == Action.RIGHT_CLICK_BLOCK)) {
            e.setCancelled(true);
            String id = it.getItemMeta().getPersistentDataContainer().get(kitKey, PersistentDataType.STRING);
            if ("objets".equals(id)) openSecrets(p);
            else openMain(p);
            return;
        }
        if (builder(p)) return;
        if (e.getAction() == Action.RIGHT_CLICK_BLOCK && openable(e.getClickedBlock())) return;
        if (e.getAction() == Action.RIGHT_CLICK_BLOCK || e.getAction() == Action.PHYSICAL) e.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
    }

    static boolean openable(Block b) {
        if (b == null) return false;
        Material m = b.getType();
        if (m == Material.IRON_DOOR || m == Material.IRON_TRAPDOOR) return false;
        return org.bukkit.Tag.DOORS.isTagged(m) || org.bukkit.Tag.FENCE_GATES.isTagged(m) || org.bukkit.Tag.TRAPDOORS.isTagged(m);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof U.Gui g) {
            e.setCancelled(true);
            if (e.getClickedInventory() != g.inv || !(e.getWhoClicked() instanceof Player p)) return;
            var a = g.actions.get(e.getRawSlot());
            if (a == null || e.getClick() == org.bukkit.event.inventory.ClickType.DOUBLE_CLICK) return;
            var click = e.getClick();
            Bukkit.getScheduler().runTask(this, () -> {
                if (p.isOnline() && p.getOpenInventory().getTopInventory().getHolder() == g) a.accept(click);
            });
            return;
        }
        if (e.getWhoClicked() instanceof Player p && inWorld(p) && !builder(p)
                && (isKit(e.getCurrentItem()) || isKit(e.getCursor()) || (e.getClick() == org.bukkit.event.inventory.ClickType.NUMBER_KEY
                && e.getHotbarButton() >= 0 && isKit(p.getInventory().getItem(e.getHotbarButton()))))) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof U.Gui) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent e) {
        if (inWorld(e.getPlayer()) && !builder(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (world != null && e.getBlock().getWorld().equals(world) && !builder(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (world != null && e.getBlock().getWorld().equals(world) && !builder(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDamage(EntityDamageEvent e) {
        if (world != null && e.getEntity().getWorld().equals(world)) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onFood(FoodLevelChangeEvent e) {
        if (world != null && e.getEntity().getWorld().equals(world)) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onHanging(HangingBreakEvent e) {
        if (world != null && e.getEntity().getWorld().equals(world)) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onFlow(BlockFromToEvent e) {
        if (world != null && e.getBlock().getWorld().equals(world)) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onIgnite(BlockIgniteEvent e) {
        if (world != null && e.getBlock().getWorld().equals(world)) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBurn(BlockBurnEvent e) {
        if (world != null && e.getBlock().getWorld().equals(world)) e.setCancelled(true);
    }

    // =================================================================== commandes

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length > 0 && args[0].equalsIgnoreCase("admin")) return admin(sender, args);
        if (!(sender instanceof Player p)) {
            U.msg(sender, "/studio admin <reload|info|reset|give|acheter|build|nom|secret>");
            return true;
        }
        String sub = args.length == 0 ? "" : args[0].toLowerCase(java.util.Locale.ROOT);
        switch (sub) {
            case "" -> {
                if (!inWorld(p)) goHome(p);
                else openMain(p);
            }
            case "menu" -> openMain(p);
            case "aller", "go", "home" -> goHome(p);
            case "visiter", "visit" -> {
                if (args.length < 2) {
                    openVisit(p);
                    return true;
                }
                PData d = byName(args[1]);
                if (d == null || d.parcel < 0) {
                    U.msg(p, "&c" + args[1] + " n'a pas de studio.");
                    return true;
                }
                if (!canJoinFrom(p)) {
                    U.msg(p, "&cOn va au campus depuis le lobby (&f/lobby&c).");
                    return true;
                }
                p.teleport(parcelEntrance(d.parcel));
                U.msg(p, "&7Bienvenue chez &b" + title(d) + (d.parkName.isEmpty() ? "" : " &7(de &f" + d.name + "&7)") + " &7!");
            }
            case "top", "classement" -> openTop(p);
            case "nom", "renommer", "name" -> rename(p, data(p), args, 1, false);
            case "jeu", "game" -> nameGame(p, data(p), args);
            case "lobby", "quitter" -> {
                if (inWorld(p)) goLobby(p);
            }
            default -> U.msg(p, "&7/studio [menu|aller|visiter <joueur>|top|nom <nom>|jeu <nom>|quitter]");
        }
        return true;
    }

    /** Nom affiché d'un studio : son nom choisi, sinon « Studio de pseudo ». */
    static String title(PData d) {
        return d.parkName.isEmpty() ? "Studio de " + d.name : d.parkName;
    }

    static final java.util.regex.Pattern PARK_NAME = java.util.regex.Pattern.compile("[\\p{L}0-9 '’&.!-]+");
    static final String[] PARK_BANNED = {"admin", "modo", "staff", "eemicraft", "serveur", "owner", "op"};

    /** Nom propre (studio ou jeu) : 2-24 caractères, filtres et majuscule ; null (message envoyé) si refusé. */
    String cleanName(CommandSender s, String raw, boolean admin, boolean game, PData self) {
        if (raw.length() < 2 || raw.length() > 24) {
            U.msg(s, "&cLe nom doit faire entre 2 et 24 caractères.");
            return null;
        }
        if (!PARK_NAME.matcher(raw).matches()) {
            U.msg(s, "&cLettres, chiffres, espaces et ' & . ! - seulement.");
            return null;
        }
        if (!admin) {
            String low = java.text.Normalizer.normalize(raw.toLowerCase(java.util.Locale.ROOT), java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "");
            for (String w : PARK_BANNED) {
                if (low.matches(".*\\b" + w + "\\b.*")) {
                    U.msg(s, "&cCe nom n'est pas autorisé.");
                    return null;
                }
            }
            if (!game) {
                for (PData o : players.values()) {
                    if (o != self && o.parkName.equalsIgnoreCase(raw)) {
                        U.msg(s, "&cUn autre studio s'appelle déjà comme ça.");
                        return null;
                    }
                }
            }
        }
        return Character.toUpperCase(raw.charAt(0)) + raw.substring(1);
    }

    static String joined(String[] a, int from) {
        return String.join(" ", java.util.Arrays.copyOfRange(a, from, a.length)).replaceAll("[&§].?", "").replaceAll("\\s+", " ").trim();
    }

    void rename(CommandSender s, PData d, String[] a, int from, boolean admin) {
        if (d == null) {
            U.msg(s, "&cJoueur inconnu.");
            return;
        }
        if (d.parcel < 0) {
            U.msg(s, admin ? "&c" + d.name + " n'a pas de studio." : "&cRéclame d'abord un studio (&f/studio&c).");
            return;
        }
        if (a.length <= from) {
            U.msg(s, "&7Nom actuel : &b" + title(d) + "&7. Change-le avec &f/studio nom <nom>&7, ou &f/studio nom reset&7.");
            return;
        }
        String raw = joined(a, from);
        long now = System.currentTimeMillis();
        if (!admin && now - d.renamedAt < 60_000) {
            U.msg(s, "&cAttends encore &f" + ((60_000 - (now - d.renamedAt)) / 1000 + 1) + " s &cavant de renommer ton studio.");
            return;
        }
        String name = "";
        if (!raw.equalsIgnoreCase("reset") && !raw.equalsIgnoreCase("aucun")) {
            name = cleanName(s, raw, admin, false, d);
            if (name == null) return;
        }
        d.parkName = name;
        if (!admin) d.renamedAt = now;
        d.dirty = true;
        d.save(getDataFolder(), getLogger());
        refreshParcel(d.parcel);
        U.msg(s, name.isEmpty() ? "&aLe studio reprend son nom : &b" + title(d) + "&a." : "&aLe studio s'appelle maintenant &b" + name + "&a !");
    }

    /** /studio jeu &lt;nom&gt; : nom du prochain jeu (donné à la sortie), « reset » = au hasard. */
    void nameGame(Player p, PData d, String[] a) {
        if (d.parcel < 0) {
            U.msg(p, "&cRéclame d'abord un studio (&f/studio&c).");
            return;
        }
        if (a.length < 2) {
            U.msg(p, "&7Prochain jeu : &f" + (d.nextGame.isEmpty() ? "nom au hasard" : d.nextGame) + "&7. Change-le avec &f/studio jeu <nom>&7 (ou &f/studio jeu reset&7).");
            if (!d.gameNames.isEmpty()) U.msg(p, "&7Jeux sortis : &f" + String.join("&7, &f", d.gameNames));
            return;
        }
        String raw = joined(a, 1);
        String name = "";
        if (!raw.equalsIgnoreCase("reset") && !raw.equalsIgnoreCase("aucun")) {
            name = cleanName(p, raw, false, true, d);
            if (name == null) return;
            if (d.gameNames.contains(name)) {
                U.msg(p, "&cTon studio a déjà sorti un jeu de ce nom. Fais une suite : &f" + name + " 2");
                return;
            }
        }
        d.nextGame = name;
        d.dirty = true;
        refreshParcel(d.parcel);
        U.msg(p, name.isEmpty() ? "&aLe prochain jeu aura un titre au hasard." : "&aLe prochain jeu du studio s'appellera &d" + name + "&a. Sors-le quand le studio est complet !");
    }

    private boolean admin(CommandSender s, String[] a) {
        if (!s.hasPermission("eemistudio.admin")) {
            U.msg(s, "&cRéservé aux admins.");
            return true;
        }
        String sub = a.length > 1 ? a[1].toLowerCase(java.util.Locale.ROOT) : "";
        PData t = a.length > 2 ? byName(a[2]) : null;
        switch (sub) {
            case "reload" -> {
                readConfig();
                stopAllShows();
                for (int i = 0; i < geo.parcels; i++) refreshParcel(i);
                plazaLabel();
                for (Player p : Bukkit.getOnlinePlayers()) {
                    if (packed.remove(p.getUniqueId())) p.removeResourcePack(PACK_UUID);
                    updatePack(p, 1L);
                }
                U.msg(s, "&aConfiguration rechargée. Le nombre de studios change au redémarrage.");
            }
            case "info" -> {
                if (t == null) {
                    int claimed = 0;
                    for (UUID u : owners) if (u != null) claimed++;
                    int cubes = 0, walkers = 0;
                    for (Show sh : shows.values()) cubes += sh.size();
                    for (Staff c : staffs.values()) walkers += c.size();
                    U.msg(s, "&7Studios " + claimed + "/" + geo.parcels + ", animés " + shows.size() + " (" + cubes + " objets, " + walkers + " personnages)"
                            + ", pose en cours : " + (placer.busy() ? "oui" : "non") + ", états invalides " + (placer.invalidCount() + badStates.size()));
                } else {
                    U.msg(s, "&f" + t.name + " &7: studio " + t.parcel + ", pixels " + U.eur(t.money) + ", borne " + U.eur(t.pending) + ", achats " + t.bought.size()
                            + "/" + Defs.PURCHASES.size() + ", jeux " + t.gameNames.size() + ", cycles " + t.rides + ", secrets " + t.secrets + ", revenu " + U.eur(rate(t)) + "/s");
                }
            }
            case "reset" -> {
                if (t == null) {
                    U.msg(s, "&c/studio admin reset <joueur> [garder]");
                    return true;
                }
                int i = t.parcel;
                // « reset <joueur> garder » = tout à zéro (pixels, achats, jeux, secrets) mais même studio
                boolean keep = a.length >= 4 && a[3].equalsIgnoreCase("garder") && i >= 0 && i < owners.length;
                if (i >= 0) stopShow(i);
                PData fresh = new PData(t.uuid);
                fresh.name = t.name;
                if (keep) {
                    fresh.parcel = i;
                    fresh.resetRun();
                    fresh.lastSeen = System.currentTimeMillis();
                }
                fresh.dirty = true;
                players.put(t.uuid, fresh);
                fresh.save(getDataFolder(), getLogger());
                if (keep) {
                    saveData();
                    redraw(i);
                    refreshParcel(i);
                    U.msg(s, "&a" + t.name + " remis à zéro, il garde le studio " + i + ".");
                    return true;
                }
                if (i >= 0 && i < owners.length) {
                    owners[i] = null;
                    saveData();
                    redraw(i);
                    refreshParcel(i);
                }
                U.msg(s, "&a" + t.name + " remis à zéro" + (i >= 0 ? ", studio " + i + " libéré." : "."));
            }
            case "give" -> {
                if (t == null || a.length < 4) {
                    U.msg(s, "&c/studio admin give <joueur> <montant>");
                    return true;
                }
                try {
                    double v = Double.parseDouble(a[3].replace(",", "."));
                    t.money = Math.max(0, t.money + v);
                    t.dirty = true;
                    U.msg(s, "&a" + t.name + " : " + U.eur(t.money));
                } catch (NumberFormatException ex) {
                    U.msg(s, "&cMontant invalide.");
                }
            }
            case "acheter" -> {
                if (t == null || t.parcel < 0 || a.length < 4) {
                    U.msg(s, "&c/studio admin acheter <joueur> <nombre|tout>");
                    return true;
                }
                int n;
                try {
                    n = a[3].equalsIgnoreCase("tout") ? Defs.PURCHASES.size() : Integer.parseInt(a[3]);
                } catch (NumberFormatException ex) {
                    U.msg(s, "&cNombre invalide.");
                    return true;
                }
                for (int k = 0; k < Defs.PURCHASES.size() && k < n; k++) t.bought.add(Defs.PURCHASES.get(k).id());
                t.dirty = true;
                redraw(t.parcel);
                refreshParcel(t.parcel);
                U.msg(s, "&a" + t.name + " : " + t.bought.size() + " achats.");
            }
            case "build" -> {
                streetVersion = 0;
                saveData();
                U.msg(s, "&eAvenue et studios reconstruits au prochain démarrage (ou &f/studio admin build maintenant&e).");
                if (a.length > 2 && a[2].equalsIgnoreCase("maintenant")) {
                    streetReady = false;
                    stopAllShows();
                    startup();
                }
            }
            case "nom" -> rename(s, t, a, 3, true);
            case "secret" -> {
                if (t == null || a.length < 4 || Defs.secret(a[3]) == null) {
                    U.msg(s, "&c/studio admin secret <joueur> <chandelle|renard|flacon|canape|chatgpt>");
                    return true;
                }
                Player tp = Bukkit.getPlayer(t.uuid);
                discover(t, a[3], tp == null ? null : tp.getEyeLocation().add(tp.getLocation().getDirection().multiply(2)));
                U.msg(s, "&aTrouvé pour " + t.name + ".");
            }
            default -> U.msg(s, "&7/studio admin secret <joueur> <id> | reload | info [joueur] | reset <joueur> | nom <joueur> <nom|reset> | give <joueur> <montant> | acheter <joueur> <n|tout> | build [maintenant]");
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command c, String l, String[] a) {
        List<String> r = new ArrayList<>();
        if (a.length == 1) {
            for (String x : new String[]{"menu", "aller", "visiter", "top", "nom", "jeu", "quitter"}) if (x.startsWith(a[0].toLowerCase())) r.add(x);
            if (s.hasPermission("eemistudio.admin") && "admin".startsWith(a[0].toLowerCase())) r.add("admin");
        } else if (a.length == 2 && a[0].equalsIgnoreCase("visiter")) {
            for (int i = 0; i < owners.length; i++) {
                PData d = owner(i);
                if (d != null && d.name.toLowerCase().startsWith(a[1].toLowerCase())) r.add(d.name);
            }
        } else if (a.length == 2 && a[0].equalsIgnoreCase("admin")) {
            for (String x : new String[]{"reload", "info", "reset", "give", "acheter", "build", "nom", "secret"}) if (x.startsWith(a[1].toLowerCase())) r.add(x);
        } else if (a.length == 4 && a[0].equalsIgnoreCase("admin") && a[1].equalsIgnoreCase("secret")) {
            for (Defs.Secret sc : Defs.SECRETS) r.add(sc.id());
        } else if (a.length == 3 && a[0].equalsIgnoreCase("admin")) {
            for (PData d : players.values()) if (d.name.toLowerCase().startsWith(a[2].toLowerCase())) r.add(d.name);
        }
        return r;
    }
}
