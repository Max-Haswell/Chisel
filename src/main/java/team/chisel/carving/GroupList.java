package team.chisel.carving;

import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

import net.minecraft.block.Block;

import org.apache.commons.lang3.tuple.Pair;

import com.cricketcraft.chisel.api.carving.ICarvingGroup;
import com.cricketcraft.chisel.api.carving.ICarvingVariation;
import com.google.common.collect.Lists;
import com.google.common.collect.Maps;

public class GroupList implements Set<ICarvingGroup> {

    private class VariationWrapper {

        private ICarvingVariation v;

        private VariationWrapper(ICarvingVariation v) {
            this.v = v;
        }

        @Override
        public boolean equals(Object obj) {
            if (obj instanceof ICarvingVariation) {
                ICarvingVariation v2 = (ICarvingVariation) obj;
                return v.getBlock() == v2.getBlock()
                    && (v.getBlockMeta() == v2.getBlockMeta() || v.getItemMeta() == v2.getItemMeta());
            } else if (obj instanceof VariationWrapper) {
                return equals(((VariationWrapper) obj).v);
            }
            return false;
        }

        @Override
        public int hashCode() {
            // Deliberately ignores the metadata: two variations of the same block are considered equal when either
            // their block meta or their item meta matches, so the hash must not depend on the meta either.
            // A variation without a block cannot be hashed by block, but it must not throw either - fall back to the
            // wrapper's identity hash so the entry stays reachable through the wrapper itself.
            Block block = v.getBlock();
            return block == null ? System.identityHashCode(this) : block.hashCode();
        }
    }

    private class VariationKey implements ICarvingVariation {

        Pair<Block, Integer> data;

        private VariationKey(Block block, int blockMeta) {
            data = Pair.of(block, blockMeta);
        }

        @Override
        public Block getBlock() {
            return data.getLeft();
        }

        @Override
        public int getBlockMeta() {
            return data.getRight();
        }

        @Override
        public int getItemMeta() {
            return data.getRight();
        }

        @Override
        public int getOrder() {
            return 0;
        }

        @Override
        public String toString() {
            return data.toString();
        }
    }

    private HashMap<String, ICarvingGroup> groups = Maps.newHashMap();
    private HashMap<VariationWrapper, ICarvingGroup> lookup = Maps.newHashMap();

    /**
     * Cache for {@link #getGroupByOre(String)}. {@code null} means "has to be rebuilt", which is what every
     * structural change does. Building it up front turned every single group lookup into a linear scan over all
     * groups, and that lookup happens on every chisel click, every sound and all over NEI.
     */
    private HashMap<String, ICarvingGroup> oreIndex = null;

    private void invalidateOreIndex() {
        oreIndex = null;
    }

    private void rebuildOreIndex() {
        HashMap<String, ICarvingGroup> index = Maps.newHashMap();
        for (ICarvingGroup group : groups.values()) {
            String oreName = group.getOreName();
            if (oreName != null && !index.containsKey(oreName)) {
                index.put(oreName, group);
            }
        }
        oreIndex = index;
    }

    @Override
    public int size() {
        return groups.size();
    }

    @Override
    public boolean isEmpty() {
        return groups.isEmpty();
    }

    @Override
    public boolean contains(Object o) {
        if (o instanceof ICarvingGroup) {
            return groups.containsKey(((ICarvingGroup) o).getName());
        }
        return false;
    }

    @Override
    public Iterator<ICarvingGroup> iterator() {
        return groups.values()
            .iterator();
    }

    @Override
    public Object[] toArray() {
        return groups.values()
            .toArray();
    }

    @Override
    public <T> T[] toArray(T[] arr) {
        return groups.values()
            .toArray(arr);
    }

    @Override
    public boolean add(ICarvingGroup group) {
        String key = group.getName();
        if (groups.containsKey(key)) {
            return false;
        }
        for (ICarvingVariation v : group.getVariations()) {
            // The wrapper has to be used for the lookup as well: the hash of this map is the wrapper's hash (based on
            // the block), so a raw variation - whose hashCode is its own identity hash - never matches an entry. That
            // made this check a no-op and let a later group silently steal blocks from an earlier one.
            ICarvingGroup g = lookup.get(new VariationWrapper(v));
            if (g == null) {
                lookup.put(new VariationWrapper(v), group);
            }
        }
        groups.put(key, group);
        invalidateOreIndex();
        return true;
    }

    @Override
    public boolean remove(Object o) {
        if (o instanceof ICarvingGroup) {
            List<VariationWrapper> toRemove = Lists.newArrayList();
            for (VariationWrapper v : lookup.keySet()) {
                if (lookup.get(v)
                    .getName()
                    .equals(((ICarvingGroup) o).getName())) {
                    toRemove.add(v);
                }
            }
            for (VariationWrapper v : toRemove) {
                lookup.remove(v);
            }
            invalidateOreIndex();
            return groups.remove(((ICarvingGroup) o).getName()) != null;
        }
        return false;
    }

    @Override
    public boolean containsAll(Collection<?> c) {
        for (Object o : c) {
            if (!(o instanceof ICarvingGroup)) {
                return false;
            }
            if (!groups.containsKey(((ICarvingGroup) o).getName())) {
                return false;
            }
        }
        return true;
    }

    @Override
    public boolean addAll(Collection<? extends ICarvingGroup> c) {
        boolean ret = false;
        for (ICarvingGroup g : c) {
            ret |= add(g);
        }
        return ret;
    }

    @Override
    public boolean removeAll(Collection<?> c) {
        boolean ret = false;
        for (Object o : c) {
            ret |= remove(o);
        }
        return ret;
    }

    @Override
    public boolean retainAll(Collection<?> c) {
        List<ICarvingGroup> toRemove = Lists.newArrayList();
        for (ICarvingGroup group : groups.values()) {
            if (!c.contains(group)) {
                toRemove.add(group);
            }
        }
        boolean ret = false;
        for (ICarvingGroup group : toRemove) {
            ret |= remove(group);
        }
        return ret;
    }

    @Override
    public void clear() {
        groups.clear();
        lookup.clear();
        invalidateOreIndex();
    }

    public ICarvingGroup getGroup(Block block, int metadata) {
        return lookup.get(new VariationWrapper(new VariationKey(block, metadata)));
    }

    public void addVariation(String name, ICarvingVariation variation) {
        ICarvingGroup g = groups.get(name);
        if (g == null) {
            throw new NullPointerException("No group exists for name " + name);
        }
        g.addVariation(variation);
        lookup.put(new VariationWrapper(variation), g);
        invalidateOreIndex();
    }

    public ICarvingGroup getGroupByName(String groupName) {
        return groups.get(groupName);
    }

    public ICarvingGroup getGroupByOre(String oreName) {
        if (oreName == null) {
            return null;
        }

        if (oreIndex == null) {
            rebuildOreIndex();
        }

        return oreIndex.get(oreName);
    }

    /** Has to be called whenever a group changes its ore name, as that is not tracked by this class. */
    void onGroupOreNameChanged() {
        invalidateOreIndex();
    }

    public Collection<? extends String> getNames() {
        return groups.keySet();
    }

    public ICarvingVariation removeVariation(Block block, int metadata, String group) {
        ICarvingGroup g = null;
        if (group != null) {
            g = groups.get(group);
            if (g == null) {
                throw new IllegalArgumentException("No such group " + group);
            }
            // Note: the group itself must stay in the registry, only the requested variation is removed from it.
            // This used to drop the whole group, leaving its other variations orphaned in the lookup index.
        }

        VariationWrapper key = new VariationWrapper(new VariationKey(block, metadata));
        List<VariationWrapper> toRemove = Lists.newArrayList();
        for (VariationWrapper v : lookup.keySet()) {
            ICarvingGroup owner = lookup.get(v);
            if ((g == null || owner.getName()
                .equals(g.getName())) && v.equals(key)) {
                owner.removeVariation(v.v);
                toRemove.add(v);
            }
        }
        for (VariationWrapper v : toRemove) {
            lookup.remove(v);
        }
        if (!toRemove.isEmpty()) {
            invalidateOreIndex();
        }
        return toRemove.isEmpty() ? null : toRemove.get(0).v;
    }

    @Override
    public String toString() {
        return groups.toString();
    }
}
