package dev.ae2security.mixin;

import appeng.menu.AEBaseMenu;
import appeng.menu.MenuOpener;
import appeng.menu.implementations.MenuTypeBuilder;
import appeng.menu.locator.MenuLocator;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ae2security.menu.UnregisteredMenuBuilder;
import dev.ae2security.security.SecurityAccess;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;
import net.minecraftforge.common.extensions.IForgeMenuType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = MenuTypeBuilder.class, remap = false)
public abstract class MenuTypeBuilderMixin implements UnregisteredMenuBuilder {
    @Shadow private ResourceLocation id;
    @Shadow private MenuType<AEBaseMenu> menuType;

    @Shadow private AEBaseMenu fromNetwork(int containerId, Inventory inventory, FriendlyByteBuf buffer) { return null; }
    @Shadow private boolean open(Player player, MenuLocator locator, boolean fromSubMenu) { return false; }

    @WrapOperation(method = "open", at = @At(value = "INVOKE",
            target = "Lappeng/menu/locator/MenuLocator;locate(Lnet/minecraft/world/entity/player/Player;Ljava/lang/Class;)Ljava/lang/Object;"))
    private Object ae2security$authorizeOpen(MenuLocator locator, Player player, Class<?> hostType,
            Operation<Object> original) {
        Object host = original.call(locator, player, hostType);
        return host != null && SecurityAccess.opening(player, host, id) ? host : null;
    }

    /** AE2's own {@code build}, without handing the type to AE2 to register. */
    @Override
    public MenuType<?> ae2security$buildUnregistered(ResourceLocation id) {
        if (menuType != null || this.id != null) throw new IllegalStateException("The menu type was already built");
        this.id = id;
        menuType = IForgeMenuType.create(this::fromNetwork);
        MenuOpener.addOpener(menuType, this::open);
        return menuType;
    }
}
