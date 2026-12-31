package cn.tanshao.albionmk1;

import com.tacz.guns.api.DefaultAssets;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.attachment.AttachmentType;
import com.tacz.guns.api.item.nbt.AttachmentItemDataAccessor;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

public final class Gear {
    public static final ResourceLocation LAKE = id("falcon_lake_stock");
    public static final ResourceLocation WIND = id("falcon_windeye");
    public static final ResourceLocation MAGNIFIER = id("falcon_windeye_magnifier");
    public static final ResourceLocation JACKDAW = id("falcon_jackdaw");
    private static final String LEGACY_DEPLOY = "Mk1Deploy";
    private static final String DEPLOYED_SCOPE = "Mk1DeployedScope";
    static final String SESSION = "Mk1OpticSession";
    private static final String LASER_VIEW = "Mk1LaserView";

    public static ResourceLocation id(String name) { return ResourceLocation.fromNamespaceAndPath(Mk1.ID, name); }

    public static boolean matches(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        IGun gun = IGun.getIGunOrNull(stack);
        if (gun == null) return false;
        ResourceLocation id = gun.getGunId(stack);
        return Mk1.ID.equals(id.getNamespace()) && Rules.INSTANCE.guns().contains(id.getPath());
    }

    public static boolean sword(ItemStack stack) {
        return matches(stack) && LAKE.equals(((IGun) stack.getItem()).getAttachmentId(stack, AttachmentType.STOCK));
    }

    public static ResourceLocation scope(ItemStack stack) {
        return matches(stack) ? ((IGun) stack.getItem()).getAttachmentId(stack, AttachmentType.SCOPE) : null;
    }

    public static CompoundTag scopeTag(ItemStack stack) {
        return matches(stack) ? ((IGun) stack.getItem()).getAttachmentTag(stack, AttachmentType.SCOPE) : null;
    }

    public static boolean windeye(ResourceLocation id) {
        return WIND.equals(id) || MAGNIFIER.equals(id);
    }

    static OpticData.Profile optic(ResourceLocation scope) {
        if (scope == null) return null;
        if (DefaultAssets.isEmptyAttachmentId(scope)) return OpticData.DATA.ironSight();
        return Mk1.ID.equals(scope.getNamespace()) ? OpticData.DATA.scopes().get(scope.getPath()) : null;
    }

    private static ResourceLocation laserId(ItemStack stack) {
        if (!matches(stack)) return null;
        IGun gun = (IGun) stack.getItem();
        var id = gun.getAttachmentId(stack, AttachmentType.LASER);
        if (!Mk1.ID.equals(id.getNamespace()) || !OpticData.DATA.lasers().contains(id.getPath())) return null;
        return id;
    }

    static boolean laserAim(ItemStack stack) {
        if (stack == null || stack.getTag() == null || !stack.getTag().contains(LASER_VIEW)) return false;
        var laser = laserId(stack);
        if (laser == null) return false;
        var view = stack.getTag().getCompound(LASER_VIEW);
        return laser.toString().equals(view.getString("Laser")) && scope(stack).toString().equals(view.getString("Scope"));
    }

    static void checkView(ItemStack stack) {
        var tag = stack.getTag();
        if (tag == null || !matches(stack)) return;
        if (tag.contains(LASER_VIEW) && !laserAim(stack)) tag.remove(LASER_VIEW);
        var key = scope(stack);
        if (tag.contains(DEPLOYED_SCOPE) && !key.toString().equals(tag.getString(DEPLOYED_SCOPE))) {
            tag.remove(DEPLOYED_SCOPE);
            tag.remove(SESSION);
        }
        if (!windeye(key)) return;
        var part = scopeTag(stack);
        if (part == null || !part.contains(LEGACY_DEPLOY)) return;
        // Preserve the deliberately opened sight on a 1.0.0 rifle. Newly
        // installed loose parts have their legacy flags stripped by refit().
        if (part.getBoolean(LEGACY_DEPLOY) && part.hasUUID(SESSION)) {
            tag.putString(DEPLOYED_SCOPE, key.toString());
            tag.putUUID(SESSION, part.getUUID(SESSION));
        }
        part.remove(LEGACY_DEPLOY);
        part.remove(SESSION);
    }

    static boolean deployed(ItemStack gun) {
        var tag = gun.getTag();
        if (tag == null || !tag.contains(DEPLOYED_SCOPE)) return false;
        var key = scope(gun);
        return windeye(key) && key.toString().equals(tag.getString(DEPLOYED_SCOPE));
    }

    /** A scope refit resets both the zoom index and deployment, as in
     * GunItemState.apply_attachments. An unrelated muzzle/stock change does neither. */
    public static void refit(ItemStack before, ItemStack gun) {
        if (!matches(gun)) return;
        var tag = gun.getOrCreateTag();
        if (java.util.Objects.equals(scopeTag(before), scopeTag(gun))) {
            if (!java.util.Objects.equals(laserId(before), laserId(gun))) tag.remove(LASER_VIEW);
            return;
        }
        tag.remove(LASER_VIEW);
        tag.remove(DEPLOYED_SCOPE);
        tag.remove(SESSION);
        var part = scopeTag(gun);
        if (part == null || !Mk1.ID.equals(scope(gun).getNamespace())) return;
        part.remove(LEGACY_DEPLOY);
        part.remove(SESSION);
        part.remove(AttachmentItemDataAccessor.ZOOM_NUMBER_TAG);
    }

    /** Called server-side from TaCZ's own zoom packet. Never add a synthetic
     * power to the optic itself, since it may be unmounted and used elsewhere. */
    public static boolean cycle(ItemStack stack) {
        var laser = laserId(stack);
        if (laser == null) return false;
        var key = scope(stack);
        var profile = optic(key);
        if (profile == null) return false;
        var tag = scopeTag(stack);
        var view = profile.effective(deployed(stack));
        int current = tag == null ? 0 : view.slot(AttachmentItemDataAccessor.getZoomNumberFromTag(tag));
        int next = laserAim(stack) ? 0 : current + 1;
        boolean canted = next == view.zoom().length;
        if (canted) {
            // The mode belongs to this particular pairing, never to a loose
            // accessory which could later be mounted on a different rifle.
            var mounted = new CompoundTag();
            mounted.putString("Scope", key.toString());
            mounted.putString("Laser", laser.toString());
            stack.getOrCreateTag().put(LASER_VIEW, mounted);
        } else stack.getOrCreateTag().remove(LASER_VIEW);
        if (tag != null) AttachmentItemDataAccessor.setZoomNumberToTag(tag, canted ? 0 : next);
        return true;
    }

    static void deploy(ItemStack stack) {
        ResourceLocation scope = scope(stack);
        if (!windeye(scope)) return;
        CompoundTag tag = scopeTag(stack);
        if (tag == null) return;
        var rifle = stack.getOrCreateTag();
        rifle.remove(LASER_VIEW);
        if (deployed(stack)) rifle.remove(DEPLOYED_SCOPE);
        else {
            rifle.putString(DEPLOYED_SCOPE, scope.toString());
            if (!rifle.hasUUID(SESSION)) rifle.putUUID(SESSION, java.util.UUID.randomUUID());
        }
        AttachmentItemDataAccessor.setZoomNumberToTag(tag, 0);
    }
}
