package dev.ae2security.menu;

import appeng.menu.AEBaseMenu;
import appeng.menu.implementations.MenuTypeBuilder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.MenuType;

/**
 * AE2 15 can only build a menu type that it registers itself under its own namespace. Later versions let an
 * add-on register the type, which this adds to {@link MenuTypeBuilder} through a mixin, so that the menu keeps
 * this mod's id and still opens through AE2's builder, where access is checked.
 */
public interface UnregisteredMenuBuilder {
    MenuType<?> ae2security$buildUnregistered(ResourceLocation id);

    @SuppressWarnings("unchecked")
    static <M extends AEBaseMenu> MenuType<M> build(MenuTypeBuilder<M, ?> builder, ResourceLocation id) {
        return (MenuType<M>) ((UnregisteredMenuBuilder) (Object) builder).ae2security$buildUnregistered(id);
    }
}
