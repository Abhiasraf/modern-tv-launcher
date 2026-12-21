package com.asraf.launcher;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Works out what the More Apps row shows: every installed TV app (plus any app pinned by hand),
 * minus Watch Now apps and hidden ones, most-launched first. Ties keep the saved manual order,
 * then go alphabetical, so the row only reshuffles once real usage builds up.
 *
 * Ids are the built-in catalog id (e.g. "youtube") when an app has one, otherwise its package name,
 * so existing hide settings keep working.
 */
final class MoreAppsResolver {

    /** Pills shown in the row; the rest stay reachable from All Apps. */
    static final int MAX_VISIBLE = 8;

    static final class Entry {
        final String id;
        final String pkg;
        final String label;
        final int launches;
        final boolean hidden;

        Entry(String id, String pkg, String label, int launches, boolean hidden) {
            this.id = id;
            this.pkg = pkg;
            this.label = label;
            this.launches = launches;
            this.hidden = hidden;
        }
    }

    private MoreAppsResolver() {
    }

    /**
     * @param catalog      built-in id -> candidate packages (first installed one wins)
     * @param excludePkgs  packages already shown as Watch Now cards
     * @param includeHidden true for the settings list, false for the row itself
     */
    static List<Entry> resolve(Context ctx, LauncherPrefs prefs, Map<String, String[]> catalog,
                               Set<String> excludePkgs, boolean includeHidden) {
        PackageManager pm = ctx.getPackageManager();
        String selfPkg = ctx.getPackageName();

        // pkg -> label for every app with a TV (leanback) launcher icon.
        Map<String, String> installed = new LinkedHashMap<>();
        collect(pm, Intent.CATEGORY_LEANBACK_LAUNCHER, installed);

        List<String> manualOrder = prefs.getUtilOrder();
        // Apps pinned by hand may only have a phone launcher icon; keep them if installed.
        for (String id : manualOrder) {
            if (catalog.containsKey(id) || installed.containsKey(id)) continue;
            String label = labelOf(pm, id);
            if (label != null) installed.put(id, label);
        }

        // Map each installed package to its catalog id, if it has one.
        Map<String, String> pkgToId = new HashMap<>();
        for (Map.Entry<String, String[]> e : catalog.entrySet()) {
            for (String pkg : e.getValue()) {
                if (installed.containsKey(pkg)) {
                    pkgToId.put(pkg, e.getKey());
                    break;
                }
            }
        }

        Set<String> hiddenIds = prefs.getHiddenUtils();
        List<Entry> out = new ArrayList<>();
        for (Map.Entry<String, String> app : installed.entrySet()) {
            String pkg = app.getKey();
            if (pkg.equals(selfPkg) || excludePkgs.contains(pkg)) continue;
            String id = pkgToId.containsKey(pkg) ? pkgToId.get(pkg) : pkg;
            boolean hidden = hiddenIds.contains(id) || hiddenIds.contains(pkg);
            if (hidden && !includeHidden) continue;
            out.add(new Entry(id, pkg, app.getValue(), prefs.getLaunchCount(pkg), hidden));
        }

        Collections.sort(out, (a, b) -> {
            if (a.launches != b.launches) return Integer.compare(b.launches, a.launches);
            int ia = rank(manualOrder, a);
            int ib = rank(manualOrder, b);
            if (ia != ib) return Integer.compare(ia, ib);
            return a.label.toLowerCase(Locale.ROOT).compareTo(b.label.toLowerCase(Locale.ROOT));
        });
        return out;
    }

    /** The ids the row should show, in order. */
    static List<String> visibleIds(Context ctx, LauncherPrefs prefs, Map<String, String[]> catalog,
                                   Set<String> excludePkgs) {
        List<Entry> all = resolve(ctx, prefs, catalog, excludePkgs, false);
        List<String> ids = new ArrayList<>(Math.min(all.size(), MAX_VISIBLE));
        for (int i = 0; i < all.size() && i < MAX_VISIBLE; i++) ids.add(all.get(i).id);
        return ids;
    }

    private static int rank(List<String> manualOrder, Entry e) {
        int i = manualOrder.indexOf(e.id);
        if (i < 0) i = manualOrder.indexOf(e.pkg);
        return i < 0 ? Integer.MAX_VALUE : i;
    }

    private static void collect(PackageManager pm, String category, Map<String, String> out) {
        Intent intent = new Intent(Intent.ACTION_MAIN).addCategory(category);
        List<ResolveInfo> list;
        try {
            list = pm.queryIntentActivities(intent, 0);
        } catch (Exception e) {
            return;
        }
        for (ResolveInfo ri : list) {
            String pkg = ri.activityInfo.packageName;
            if (out.containsKey(pkg)) continue;
            CharSequence cs = ri.loadLabel(pm);
            out.put(pkg, (cs != null && cs.length() > 0) ? cs.toString() : pkg);
        }
    }

    private static String labelOf(PackageManager pm, String pkg) {
        try {
            CharSequence cs = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0));
            return (cs != null && cs.length() > 0) ? cs.toString() : pkg;
        } catch (Exception e) {
            return null; // not installed (or disabled)
        }
    }
}
