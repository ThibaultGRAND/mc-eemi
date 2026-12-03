package fr.eemicraft.casino;

import java.lang.reflect.Method;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.RegisteredServiceProvider;

/**
 * Argent du SkyBlock (S-Economy, via Vault) lu et debite par reflexion : aucune dependance de compilation.
 * Interface net.milkbowl.vault.economy.Economy : getBalance(OfflinePlayer), withdrawPlayer(OfflinePlayer, double)
 * qui renvoie un EconomyResponse avec transactionSuccess().
 */
final class Change {
    private static final String ECONOMY = "net.milkbowl.vault.economy.Economy";

    private Object provider() throws Exception {
        for (Class<?> c : Bukkit.getServicesManager().getKnownServices()) {
            if (c.getName().equals(ECONOMY)) {
                RegisteredServiceProvider<?> r = Bukkit.getServicesManager().getRegistration(c);
                return r == null ? null : r.getProvider();
            }
        }
        return null;
    }

    private Class<?> economyClass(Object prov) {
        for (Class<?> c : Bukkit.getServicesManager().getKnownServices()) {
            if (c.getName().equals(ECONOMY) && c.isInstance(prov)) {
                return c;
            }
        }
        return null;
    }

    /** Solde du portefeuille, ou -1 si l'economie est introuvable. */
    double balance(OfflinePlayer p) {
        try {
            Object prov = provider();
            Class<?> c = prov == null ? null : economyClass(prov);
            if (c == null) {
                return -1;
            }
            Method m = c.getMethod("getBalance", OfflinePlayer.class);
            return ((Number) m.invoke(prov, p)).doubleValue();
        } catch (Throwable t) {
            return -1;
        }
    }

    /** Debite le portefeuille ; vrai seulement si Vault confirme la transaction. */
    boolean withdraw(OfflinePlayer p, double amount) {
        try {
            Object prov = provider();
            Class<?> c = prov == null ? null : economyClass(prov);
            if (c == null) {
                return false;
            }
            Object resp = c.getMethod("withdrawPlayer", OfflinePlayer.class, double.class).invoke(prov, p, amount);
            if (resp == null) {
                return false;
            }
            Method ok = resp.getClass().getMethod("transactionSuccess");
            ok.setAccessible(true);
            return Boolean.TRUE.equals(ok.invoke(resp));
        } catch (Throwable t) {
            return false;
        }
    }
}
