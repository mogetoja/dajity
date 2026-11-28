package pl.dajitemy;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class DajPlugin extends JavaPlugin implements Listener, TabExecutor {

    /** Kategorie: klucz w pliku, komenda dawania, komenda administracyjna, ladna nazwa */
    private enum Kat {
        EVE("eve", "dajeve", "adajeve", "eve"),
        MIECZ("miecz", "dajmiecz", "adajmiecz", "miecz"),
        TOOLSY("toolsy", "dajtoolsy", "adajtoolsy", "toolsy"),
        SET("set", "dajseta", "adajseta", "set");

        final String klucz, dajCmd, adminCmd, nazwa;

        Kat(String klucz, String dajCmd, String adminCmd, String nazwa) {
            this.klucz = klucz;
            this.dajCmd = dajCmd;
            this.adminCmd = adminCmd;
            this.nazwa = nazwa;
        }
    }

    /** Holder pozwalajacy rozpoznac nasze GUI */
    private static class GuiHolder implements InventoryHolder {
        final Kat kat;
        final String nazwa;
        Inventory inv;

        GuiHolder(Kat kat, String nazwa) {
            this.kat = kat;
            this.nazwa = nazwa;
        }

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private static final String PREFIX = ChatColor.GOLD + "[Daj] " + ChatColor.RESET;

    private File dataFile;
    private YamlConfiguration data;
    private final Map<String, Kat> daj = new HashMap<String, Kat>();
    private final Map<String, Kat> admin = new HashMap<String, Kat>();
    /** Komendy dajace jedna czesc seta: komenda -> koncowka nazwy materialu */
    private final Map<String, String> czesci = new HashMap<String, String>();

    @Override
    public void onEnable() {
        if (!getDataFolder().exists()) {
            getDataFolder().mkdirs();
        }
        dataFile = new File(getDataFolder(), "data.yml");
        data = YamlConfiguration.loadConfiguration(dataFile);

        for (Kat k : Kat.values()) {
            daj.put(k.dajCmd, k);
            admin.put(k.adminCmd, k);
            getCommand(k.dajCmd).setExecutor(this);
            getCommand(k.dajCmd).setTabCompleter(this);
            getCommand(k.adminCmd).setExecutor(this);
            getCommand(k.adminCmd).setTabCompleter(this);
        }
        czesci.put("dajbanie", "BANIA");
        czesci.put("dajklate", "_CHESTPLATE");
        czesci.put("dajspodnie", "_LEGGINGS");
        czesci.put("dajbuty", "_BOOTS");
        for (String c : czesci.keySet()) {
            getCommand(c).setExecutor(this);
            getCommand(c).setTabCompleter(this);
        }
        Bukkit.getPluginManager().registerEvents(this, this);
    }

    // ------------------------------------------------------------ dane

    private void zapisz() {
        try {
            data.save(dataFile);
        } catch (IOException e) {
            getLogger().severe("Nie udalo sie zapisac data.yml: " + e.getMessage());
        }
    }

    private String sciezka(Kat k, String nazwa) {
        return k.klucz + "." + nazwa.toLowerCase(Locale.ROOT);
    }

    private List<ItemStack> pobierz(Kat k, String nazwa) {
        List<ItemStack> wynik = new ArrayList<ItemStack>();
        List<?> lista = data.getList(sciezka(k, nazwa));
        if (lista == null) {
            return null;
        }
        for (Object o : lista) {
            if (o instanceof ItemStack) {
                wynik.add((ItemStack) o);
            }
        }
        return wynik;
    }

    private Set<String> nazwy(Kat k) {
        ConfigurationSection sec = data.getConfigurationSection(k.klucz);
        if (sec == null) {
            return new java.util.TreeSet<String>();
        }
        return new java.util.TreeSet<String>(sec.getKeys(false));
    }

    /** Czy material pasuje do czesci seta. "BANIA" = dowolna glowa/czaszka (nie helm). */
    private static boolean pasuje(Material m, String koncowka) {
        String n = m.name();
        if (koncowka.equals("BANIA")) {
            if (n.contains("PATTERN") || n.contains("SHERD") || n.contains("BANNER")) {
                return false;
            }
            // PLAYER_HEAD, ZOMBIE_HEAD, SKELETON_SKULL, ... oraz stare SKULL_ITEM / SKULL
            return n.contains("HEAD") || n.contains("SKULL");
        }
        return n.endsWith(koncowka);
    }

    private static boolean pusty(ItemStack i) {
        return i == null || i.getType() == Material.AIR || i.getAmount() <= 0;
    }

    // ------------------------------------------------------------ komendy

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        String name = cmd.getName().toLowerCase(Locale.ROOT);
        if (daj.containsKey(name)) {
            return komendaDaj(sender, daj.get(name), name, args, null);
        }
        if (czesci.containsKey(name)) {
            return komendaDaj(sender, Kat.SET, name, args, czesci.get(name));
        }
        if (admin.containsKey(name)) {
            return komendaAdmin(sender, admin.get(name), name, args);
        }
        return false;
    }

    private boolean komendaDaj(CommandSender sender, Kat k, String cmd, String[] args, String koncowka) {
        if (!sender.hasPermission("dajitemy.daj")) {
            sender.sendMessage(PREFIX + ChatColor.RED + "Brak uprawnien.");
            return true;
        }
        if (args.length < 2) {
            sender.sendMessage(PREFIX + ChatColor.RED + "Uzycie: /" + cmd + " <nick> <nazwa/liczba> [ilosc]");
            return true;
        }

        Player cel = Bukkit.getPlayerExact(args[0]);
        if (cel == null) {
            sender.sendMessage(PREFIX + ChatColor.RED + "Gracz " + args[0] + " nie jest online.");
            return true;
        }

        String nazwa = args[1];
        List<ItemStack> items = pobierz(k, nazwa);
        if (items == null || items.isEmpty()) {
            sender.sendMessage(PREFIX + ChatColor.RED + "Nie ma takiego (" + k.nazwa + "): " + nazwa
                    + ". Dodaj przez /" + k.adminCmd + " dodaj " + nazwa);
            return true;
        }

        if (koncowka != null) {
            List<ItemStack> czesc = new ArrayList<ItemStack>();
            for (ItemStack i : items) {
                if (pasuje(i.getType(), koncowka)) {
                    czesc.add(i);
                }
            }
            if (czesc.isEmpty()) {
                sender.sendMessage(PREFIX + ChatColor.RED + "Set '" + nazwa + "' nie ma tej czesci.");
                return true;
            }
            items = czesc;
        }

        int ilosc = 1;
        if (args.length >= 3) {
            try {
                ilosc = Integer.parseInt(args[2]);
            } catch (NumberFormatException e) {
                sender.sendMessage(PREFIX + ChatColor.RED + "Ilosc musi byc liczba.");
                return true;
            }
            if (ilosc < 1 || ilosc > 10000) {
                sender.sendMessage(PREFIX + ChatColor.RED + "Ilosc musi byc od 1 do 10000.");
                return true;
            }
        }

        for (ItemStack wzor : items) {
            long lacznie = (long) wzor.getAmount() * ilosc;
            int max = Math.max(1, wzor.getMaxStackSize());
            while (lacznie > 0) {
                int porcja = (int) Math.min(max, lacznie);
                ItemStack kopia = wzor.clone();
                kopia.setAmount(porcja);
                Map<Integer, ItemStack> reszta = cel.getInventory().addItem(kopia);
                for (ItemStack nadmiar : reszta.values()) {
                    cel.getWorld().dropItemNaturally(cel.getLocation(), nadmiar);
                }
                lacznie -= porcja;
            }
        }

        sender.sendMessage(PREFIX + ChatColor.GREEN + "Dano " + cel.getName() + " " + k.nazwa + " '"
                + nazwa + "' x" + ilosc + ".");
        if (sender != cel) {
            cel.sendMessage(PREFIX + ChatColor.GREEN + "Otrzymales " + k.nazwa + " '" + nazwa + "' x" + ilosc + ".");
        }
        return true;
    }

    private boolean komendaAdmin(CommandSender sender, Kat k, String cmd, String[] args) {
        if (!sender.hasPermission("dajitemy.admin")) {
            sender.sendMessage(PREFIX + ChatColor.RED + "Brak uprawnien.");
            return true;
        }
        if (args.length == 0) {
            sender.sendMessage(PREFIX + ChatColor.RED + "Uzycie: /" + cmd + " <dodaj|usun|lista> [nazwa/liczba]");
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);

        if (sub.equals("lista")) {
            Set<String> n = nazwy(k);
            if (n.isEmpty()) {
                sender.sendMessage(PREFIX + ChatColor.YELLOW + "Brak zapisanych (" + k.nazwa + ").");
            } else {
                sender.sendMessage(PREFIX + ChatColor.YELLOW + k.nazwa + ": " + String.join(", ", n));
            }
            return true;
        }

        if (args.length < 2) {
            sender.sendMessage(PREFIX + ChatColor.RED + "Uzycie: /" + cmd + " " + sub + " <nazwa/liczba>");
            return true;
        }
        String nazwa = args[1];

        if (sub.equals("usun")) {
            if (pobierz(k, nazwa) == null) {
                sender.sendMessage(PREFIX + ChatColor.RED + "Nie ma takiego: " + nazwa);
                return true;
            }
            data.set(sciezka(k, nazwa), null);
            zapisz();
            sender.sendMessage(PREFIX + ChatColor.GREEN + "Usunieto " + k.nazwa + " '" + nazwa + "'.");
            return true;
        }

        if (sub.equals("dodaj")) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(PREFIX + ChatColor.RED + "Tylko gracz moze otworzyc GUI.");
                return true;
            }
            Player p = (Player) sender;
            GuiHolder holder = new GuiHolder(k, nazwa.toLowerCase(Locale.ROOT));
            String tytul = ChatColor.DARK_GRAY + "Ustaw " + k.nazwa + ": " + nazwa;
            if (tytul.length() > 32) {
                tytul = tytul.substring(0, 32);
            }
            Inventory inv = Bukkit.createInventory(holder, 54, tytul);
            holder.inv = inv;

            // jesli juz istnieje - wczytaj, zeby mozna bylo edytowac
            List<ItemStack> istniejace = pobierz(k, nazwa);
            if (istniejace != null) {
                for (ItemStack i : istniejace) {
                    inv.addItem(i.clone());
                }
            }
            p.openInventory(inv);
            p.sendMessage(PREFIX + ChatColor.YELLOW + "Wloz itemy do GUI i zamknij okno, zeby zapisac. "
                    + "Puste GUI = nic nie zapisze.");
            return true;
        }

        sender.sendMessage(PREFIX + ChatColor.RED + "Uzycie: /" + cmd + " <dodaj|usun|lista> [nazwa/liczba]");
        return true;
    }

    // ------------------------------------------------------------ GUI

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getInventory().getHolder() instanceof GuiHolder)) {
            return;
        }
        GuiHolder holder = (GuiHolder) e.getInventory().getHolder();

        List<ItemStack> lista = new ArrayList<ItemStack>();
        for (ItemStack i : e.getInventory().getContents()) {
            if (!pusty(i)) {
                lista.add(i.clone());
            }
        }

        if (lista.isEmpty()) {
            e.getPlayer().sendMessage(PREFIX + ChatColor.RED + "GUI bylo puste - nic nie zapisano.");
            return;
        }

        data.set(sciezka(holder.kat, holder.nazwa), lista);
        zapisz();
        e.getPlayer().sendMessage(PREFIX + ChatColor.GREEN + "Zapisano " + holder.kat.nazwa + " '"
                + holder.nazwa + "' (" + lista.size() + " slotow). Daj: /" + holder.kat.dajCmd
                + " <nick> " + holder.nazwa + " [ilosc]");
    }

    // ------------------------------------------------------------ tab complete

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        String name = cmd.getName().toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<String>();

        if (daj.containsKey(name) || czesci.containsKey(name)) {
            Kat k = czesci.containsKey(name) ? Kat.SET : daj.get(name);
            if (args.length == 1) {
                for (Player p : Bukkit.getOnlinePlayers()) {
                    if (p.getName().toLowerCase(Locale.ROOT).startsWith(args[0].toLowerCase(Locale.ROOT))) {
                        out.add(p.getName());
                    }
                }
            } else if (args.length == 2) {
                filtruj(nazwy(k), args[1], out);
            }
        } else if (admin.containsKey(name)) {
            Kat k = admin.get(name);
            if (args.length == 1) {
                filtruj(java.util.Arrays.asList("dodaj", "usun", "lista"), args[0], out);
            } else if (args.length == 2 && !args[0].equalsIgnoreCase("lista")) {
                filtruj(nazwy(k), args[1], out);
            }
        }
        return out;
    }

    private void filtruj(java.util.Collection<String> zrodlo, String prefix, List<String> out) {
        for (String s : zrodlo) {
            if (s.toLowerCase(Locale.ROOT).startsWith(prefix.toLowerCase(Locale.ROOT))) {
                out.add(s);
            }
        }
    }
}
