package dev.ae2security.client;

import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import com.mojang.blaze3d.platform.InputConstants;

import appeng.client.Point;
import appeng.client.gui.style.BackgroundGenerator;
import appeng.client.gui.style.PaletteColor;
import appeng.client.gui.style.ScreenStyle;
import appeng.client.gui.style.StyleManager;
import appeng.client.gui.widgets.AE2Button;
import appeng.client.gui.widgets.AETextField;
import appeng.client.gui.widgets.OpenGuideButton;
import appeng.client.gui.widgets.VerticalButtonBar;
import appeng.core.AEConfig;
import dev.ae2security.MESecurity;
import dev.ae2security.menu.SecurityMenu;
import dev.ae2security.network.DenialLog;
import dev.ae2security.network.EditPolicy;
import dev.ae2security.network.PlayerFilter;
import dev.ae2security.network.PlayerSearchResult;
import dev.ae2security.network.PolicyEditResult;
import dev.ae2security.network.PolicySnapshot;
import dev.ae2security.security.OwnershipConfirmation;
import dev.ae2security.security.Permission;
import guideme.GuidesCommon;
import guideme.PageAnchor;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/**
 * The owner's management screen, laid out like an AE2 terminal: a framed AE2 background with
 * the guide in AE2's left toolbar, a searchable and filtered player list with AE2's scrollbar (one
 * notch per page of server results), and the selected player's access on the right. The line along
 * the bottom shows the last stranger who was denied and opens the log, which takes the list's place.
 */
public final class SecurityScreen extends AbstractContainerScreen<SecurityMenu> {
    private static final int PAGE_SIZE = PlayerSearchResult.PAGE_SIZE;

    private final ScreenStyle style;
    private final PlayerRowButton[] playerRows = new PlayerRowButton[PAGE_SIZE];
    private final Map<Permission, PermissionSwitch> permissionSwitches = new EnumMap<>(Permission.class);
    private final Rect2i searchBox;
    private final Rect2i listBox;
    private final Rect2i scrollBox;
    private final Rect2i details;
    private final Rect2i filterBox;
    private final Rect2i denialBox;
    private final Rect2i logBox;
    private final Rect2i logScrollBox;
    private final Rect2i backBox;

    private final FilterTab[] filterTabs = new FilterTab[PlayerFilter.values().length];
    private final DenialRowButton[] logRows = new DenialRowButton[PAGE_SIZE];

    private AETextField search;
    private AETextField transferName;
    private AE2Button trustButton;
    private TransferTabButton transferTab;
    private TransferPopup popup;
    private PlayerPageScroll pageScroll;
    private DenialRowButton lastDenial;
    /** Drives the log one entry per notch, as the list's own scrollbar drives pages. */
    private PlayerPageScroll logScroll;
    private AE2Button logBack;
    private AccessPanel access;
    private VerticalButtonBar toolbar;

    private final PlayerListState players = new PlayerListState();
    private final PendingEdits edits = new PendingEdits();
    private UUID transferConfirmation;
    private String transferInput = "";
    /** Whether the open popup sent a transfer, so the edit status it shows is its own. */
    private boolean transferRequested;
    /** A transfer's result belongs to the popup, not to the access panel. */
    private boolean lastEditWasTransfer;
    private PolicySnapshot displayed;
    /** The list opens on whoever is trusted already, or on everyone while nobody is. */
    private boolean filterChosen;
    private final ConfirmClick removal = new ConfirmClick();
    private boolean logOpen;
    private int logOffset;
    private List<DenialLog.Entry> displayedDenials = List.of();

    public SecurityScreen(SecurityMenu menu, Inventory inventory, Component title) {
        var style = StyleManager.loadStyleDoc("/screens/ae2security/security_terminal.json");
        var frame = style.getGeneratedBackground();
        super(menu, inventory, title, frame.getWidth(), frame.getHeight());
        this.style = style;
        searchBox = SecurityGui.box(style, "search", imageWidth, imageHeight);
        listBox = SecurityGui.box(style, "playerList", imageWidth, imageHeight);
        scrollBox = SecurityGui.box(style, "playerScrollbar", imageWidth, imageHeight);
        details = SecurityGui.box(style, "details", imageWidth, imageHeight);
        filterBox = SecurityGui.box(style, "filters", imageWidth, imageHeight);
        denialBox = SecurityGui.box(style, "lastDenial", imageWidth, imageHeight);
        logBox = SecurityGui.box(style, "denialLog", imageWidth, imageHeight);
        logScrollBox = SecurityGui.box(style, "denialLogScrollbar", imageWidth, imageHeight);
        backBox = SecurityGui.box(style, "denialLogBack", imageWidth, imageHeight);
    }

    @Override
    protected void init() {
        super.init();

        var help = new OpenGuideButton(button -> {
            if (minecraft != null && minecraft.player != null) {
                GuidesCommon.openGuide(minecraft.player, Identifier.parse("ae2:guide"),
                        PageAnchor.page(MESecurity.id("security_terminal.md")));
            }
        });
        help.setTooltip(Tooltip.create(Component.translatable("screen.ae2security.guide")));
        transferTab = new TransferTabButton(button -> openTransferPopup());
        toolbar = new VerticalButtonBar();
        toolbar.add(help);
        toolbar.add(transferTab);
        var logTab = new DenialLogTabButton(button -> openLog(!logOpen));
        logTab.setTooltip(Tooltip.create(Component.translatable("screen.ae2security.denials")));
        toolbar.add(logTab);
        toolbar.setPosition(style.getWidget("verticalToolbar").resolve(new Rect2i(0, 0, imageWidth, imageHeight)));
        toolbar.populateScreen(this::addRenderableWidget, new Rect2i(leftPos, topPos, imageWidth, imageHeight), null);
        toolbar.updateBeforeRender();

        search = addRenderableWidget(new FullWidthSearchField(style, font, leftPos + searchBox.getX(),
                topPos + searchBox.getY(), searchBox.getWidth(), searchBox.getHeight()));
        search.setBordered(false);
        search.setMaxLength(64);
        search.setPlaceholder(Component.translatable("screen.ae2security.search"));
        search.setMessage(Component.translatable("screen.ae2security.search"));
        search.setTooltip(Tooltip.create(Component.translatable("screen.ae2security.search_tooltip")));
        search.setValue(players.query());
        search.setResponder(value -> {
            players.setQuery(value);
            selectionChanged();
        });

        var filters = PlayerFilter.values();
        for (int i = 0; i < filters.length; i++) {
            int from = filterBox.getWidth() * i / filters.length;
            int to = filterBox.getWidth() * (i + 1) / filters.length;
            filterTabs[i] = addRenderableWidget(new FilterTab(style, filters[i], leftPos + filterBox.getX() + from,
                    topPos + filterBox.getY(), to - from, filterBox.getHeight(),
                    button -> chooseFilter(((FilterTab) button).filter)));
        }

        for (int row = 0; row < PAGE_SIZE; row++) {
            int rowIndex = row;
            playerRows[row] = addRenderableWidget(new PlayerRowButton(style, leftPos + listBox.getX() + 1,
                    topPos + listBox.getY() + 1 + row * (PlayerRowButton.HEIGHT + 1), listBox.getWidth() - 2,
                    button -> selectVisiblePlayer(rowIndex)));
        }

        pageScroll = new PlayerPageScroll(scrollBox, listBox);

        access = new AccessPanel(style, font, details);
        int left = leftPos + access.left();
        int width = access.width();
        for (int row = 0; row < Permission.editable().size(); row++) {
            var permission = Permission.editable().get(row);
            var toggle = new PermissionSwitch(style, PermissionSwitch.icon(permission),
                    Component.translatable(PermissionSwitch.key(permission)), left, topPos + access.permissionY(row),
                    width, () -> togglePermission(permission));
            permissionSwitches.put(permission, addRenderableWidget(toggle));
        }

        trustButton = addRenderableWidget(new AE2Button(left, topPos + access.trustY(), width,
                AccessPanel.BUTTON_HEIGHT, Component.empty(), button -> toggleTrust()));

        lastDenial = addRenderableWidget(new DenialRowButton(style, leftPos + denialBox.getX(),
                topPos + denialBox.getY(), denialBox.getWidth(), denialBox.getHeight(), true, entry -> openLog(true)));
        for (int row = 0; row < PAGE_SIZE; row++) {
            logRows[row] = addRenderableWidget(new DenialRowButton(style, leftPos + logBox.getX() + 1,
                    topPos + logBox.getY() + 1 + row * (PlayerRowButton.HEIGHT + 1), logBox.getWidth() - 2,
                    PlayerRowButton.HEIGHT, false, this::showDenied));
        }
        logScroll = new PlayerPageScroll(logScrollBox, logBox);
        logBack = addRenderableWidget(new AE2Button(leftPos + backBox.getX(), topPos + backBox.getY(),
                backBox.getWidth(), backBox.getHeight(), Component.translatable("gui.back"), button -> openLog(false)));

        // The popup's widgets are not children of the screen: it draws them over the dimmed
        // screen and receives all input itself while it is open.
        popup = new TransferPopup(style, font, this.width, this.height, this::transferOwnership, this::cancelTransfer);
        transferName = popup.field;
        transferName.setValue(transferInput);
        transferName.setResponder(value -> {
            transferInput = value;
            if (!edits.pending()) transferRequested = false; // editing brings the prompt back
            refreshControls();
        });

        displayed = menu.snapshot();
        if (displayed != null) {
            chooseFirstFilter();
            players.refresh(true);
        }
        refreshControls();
        // The search field takes focus by itself only for players who asked AE2 for that; otherwise the
        // inventory key would type into it instead of closing the screen.
        if (popupOpen()) setInitialFocus(transferName);
        else if (!logOpen && AEConfig.instance().isAutoFocusSearch()) setInitialFocus(search);
    }

    private void turnPage(int delta) {
        players.turnPage(delta);
        selectionChanged();
    }

    private void chooseFilter(PlayerFilter filter) {
        players.setFilter(filter);
        removal.reset();
        refreshControls();
    }

    private void chooseFirstFilter() {
        if (filterChosen) return;
        filterChosen = true;
        players.setFilter(displayed.hasTrusted() ? PlayerFilter.TRUSTED : PlayerFilter.ALL);
    }

    private void selectionChanged() {
        removal.reset();
        clearTransferConfirmation();
        refreshControls();
    }

    private void openLog(boolean open) {
        logOpen = open;
        logOffset = 0;
        search.setFocused(false);
        selectionChanged();
    }

    /** From the log to the player it names, ready to be trusted. */
    private void showDenied(DenialLog.Entry entry) {
        search.setValue("");
        players.show(entry.player(), entry.name());
        openLog(false);
    }

    /** The scrollbar moves one notch per page; follow it once the owner has moved it. */
    private void followScrollbar() {
        if (logOpen) {
            if (logScroll.page() == logOffset) return;
            logOffset = logScroll.page();
            refreshControls();
            return;
        }
        int target = pageScroll.page();
        if (menu.snapshot() != null && target != players.page()) turnPage(target - players.page());
    }

    private void selectVisiblePlayer(int row) {
        if (!players.select(row)) {
            return;
        }
        selectionChanged();
    }

    private PlayerPageScroll activeScroll() {
        return logOpen ? logScroll : pageScroll;
    }

    /** Only revision-sensitive actions need to wait for a refreshed selection. */
    private boolean busy() {
        return edits.pending() || players.searching();
    }

    private void togglePermission(Permission permission) {
        removal.reset();
        var player = players.selection();
        // A permission given to someone who is not trusted yet trusts them with it.
        if (player != null && !player.trusted()) send(EditPolicy.Action.TRUST, Permission.VIEW.bit() | permission.bit());
        else send(EditPolicy.Action.TOGGLE_PERMISSION, permission.bit());
    }

    private void toggleTrust() {
        var player = players.selection();
        if (player == null) return;
        if (!player.trusted()) send(EditPolicy.Action.TRUST, Permission.VIEW.bit());
        else if (removal.click()) send(EditPolicy.Action.REMOVE, Permission.VIEW.bit());
        else refreshControls();
    }

    /** The toolbar tab: opens the confirmation for the selected trusted player. */
    private void openTransferPopup() {
        var player = players.selection();
        if (player == null || !player.trusted() || busy()) {
            return;
        }
        transferConfirmation = player.id();
        transferInput = "";
        transferRequested = false;
        transferName.setValue("");
        refreshControls();
        setFocused(transferName);
    }

    /** The popup's Confirm: the same typed-name check and TRANSFER edit as before. */
    private void transferOwnership() {
        var player = players.selection();
        if (player == null || !player.id().equals(transferConfirmation)) {
            return;
        }
        if (OwnershipConfirmation.matches(player.name(), transferInput)) {
            transferRequested = true;
            send(EditPolicy.Action.TRANSFER, 0, transferInput);
        } else if (minecraft != null && minecraft.player != null) {
            minecraft.player.sendOverlayMessage(Component.translatable(
                    "message.ae2security.transfer_name_mismatch", player.name()));
            setFocused(transferName);
        }
    }

    private void cancelTransfer() {
        if (edits.pending()) return;
        clearTransferConfirmation();
        refreshControls();
        setFocused(transferTab);
    }

    /** The popup is open while the selected, still trusted player awaits confirmation. */
    private boolean popupOpen() {
        var player = players.selection();
        return popup != null && player != null && player.trusted() && player.id().equals(transferConfirmation);
    }

    private void refreshControls() {
        if (playerRows[0] == null) {
            return;
        }

        boolean pending = edits.pending();
        boolean searchPending = players.searching();
        var visiblePlayers = players.players();
        var player = players.selection();
        for (int row = 0; row < PAGE_SIZE; row++) {
            var button = playerRows[row];
            if (logOpen || row >= visiblePlayers.size()) {
                button.visible = false;
                button.active = false;
                continue;
            }

            var listed = visiblePlayers.get(row);
            button.show(listed, player != null && listed.id().equals(player.id()));
            button.setTooltip(Tooltip.create(SecurityScreenText.playerTooltip(listed)));
            button.visible = true;
            button.active = true;
        }

        pageScroll.show(players.page(), players.lastPage(), searchPending);
        for (var tab : filterTabs) {
            tab.visible = !logOpen;
            tab.show(tab.filter == players.filter());
        }
        search.setVisible(!logOpen);
        refreshDenials();

        boolean trusted = player != null && player.trusted();
        for (var permission : Permission.editable()) {
            boolean enabled = player != null && permission.in(player.permissions());
            var button = permissionSwitches.get(permission);
            var name = Component.translatable(PermissionSwitch.key(permission));
            var description = Component.translatable(PermissionSwitch.key(permission) + ".description");
            button.show(enabled, trusted);
            button.visible = player != null && !logOpen;
            // Trusting needs a settled revision, a toggle does not.
            button.active = trusted ? !pending : !busy();
            button.setTooltip(Tooltip.create(Component.empty()
                    .append(Component.translatable(
                            enabled ? "screen.ae2security.permission_enabled"
                                    : "screen.ae2security.permission_disabled",
                            name))
                    .append("\n")
                    .append(description.withStyle(ChatFormatting.GRAY))));
        }

        trustButton.setMessage(Component.translatable(!trusted ? "screen.ae2security.trust"
                : removal.armed() ? "screen.ae2security.remove_confirm" : "screen.ae2security.remove"));
        trustButton.setTooltip(Tooltip.create(Component.translatable(trusted ? "screen.ae2security.remove_hint"
                : "screen.ae2security.trust_hint")));
        trustButton.visible = player != null && !logOpen;
        trustButton.active = player != null && !busy();

        // Only trusted players can receive ownership.
        transferTab.active = trusted && !busy() && !logOpen;
        transferTab.setTooltip(Tooltip.create(Component.translatable(trusted
                ? "screen.ae2security.transfer" : "screen.ae2security.transfer_needs_trusted")));
        boolean confirming = popupOpen();
        popup.cancel.active = !pending;
        transferName.active = confirming && !pending;
        popup.confirm.active = confirming && !pending && !searchPending
                && OwnershipConfirmation.matches(player.name(), transferInput);
    }

    private void refreshDenials() {
        displayedDenials = menu.denials();
        lastDenial.visible = !logOpen;
        lastDenial.active = !displayedDenials.isEmpty();
        lastDenial.show(displayedDenials.isEmpty() ? null : displayedDenials.getFirst());
        int lastOffset = Math.max(0, displayedDenials.size() - PAGE_SIZE);
        logOffset = Math.min(logOffset, lastOffset);
        logScroll.show(logOffset, lastOffset, false);
        for (int row = 0; row < PAGE_SIZE; row++) {
            int index = logOffset + row;
            logRows[row].visible = logOpen && index < displayedDenials.size();
            if (logRows[row].visible) logRows[row].show(displayedDenials.get(index));
        }
        logBack.visible = logOpen;
        updateAges();
    }

    private void updateAges() {
        if (displayedDenials.isEmpty()) return;
        lastDenial.setAge(menu.age(displayedDenials.getFirst()));
        for (int row = 0; row < PAGE_SIZE && logOffset + row < displayedDenials.size(); row++) {
            logRows[row].setAge(menu.age(displayedDenials.get(logOffset + row)));
        }
    }

    private void send(EditPolicy.Action action, int mask) {
        send(action, mask, "");
    }

    private void send(EditPolicy.Action action, int mask, String confirmation) {
        var snapshot = menu.snapshot();
        var target = players.editTarget(action);
        if (snapshot == null || target == null) {
            return;
        }

        // Only permission toggles may overlap each other. Nothing is sent while a trust,
        // removal or transfer is unacknowledged: the menu keeps one result, so a second
        // acknowledgement could replace the one this screen is waiting for.
        int requestId = edits.begin(action != EditPolicy.Action.TOGGLE_PERMISSION);
        if (requestId == PendingEdits.BLOCKED) {
            return;
        }
        lastEditWasTransfer = action == EditPolicy.Action.TRANSFER;
        ClientPacketDistributor.sendToServer(new EditPolicy(menu.containerId, requestId, snapshot.revision(), target,
                action, mask, confirmation));
        refreshControls();
    }

    private void clearTransferConfirmation() {
        transferConfirmation = null;
        transferInput = "";
        transferRequested = false;
        transferName.setValue("");
        transferName.setFocused(false);
        if (getFocused() == transferName) setFocused(null);
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (displayed != menu.snapshot()) {
            var old = displayed;
            displayed = menu.snapshot();
            if (old == null || displayed == null || !old.owner().equals(displayed.owner()))
                clearTransferConfirmation();
            if (displayed != null) chooseFirstFilter();
            if (displayed != null && (old == null
                    || old.revision() != displayed.revision()
                    || old.directoryRevision() != displayed.directoryRevision()))
                players.refresh(false);
            refreshControls();
        }
        var edit = edits.accept(menu.editResult());
        if (edit != PendingEdits.Outcome.IGNORED) {
            // A lost acknowledgement or a refused toggle may not come with a new snapshot.
            if (edit == PendingEdits.Outcome.SUPERSEDED || edits.status() == PolicyEditResult.Result.REFRESH)
                players.refresh(false);
            refreshControls();
        }
        if (removal.tick() || displayedDenials != menu.denials()) refreshControls();
        updateAges();
        activeScroll().tick();
        followScrollbar();
        var request = menu.snapshot() == null ? null : players.poll(menu.containerId);
        if (request != null) ClientPacketDistributor.sendToServer(request);
        var update = players.accept(menu.searchResult());
        if (update != PlayerListState.Update.IGNORED) {
            if (update == PlayerListState.Update.SELECTION_STALE) {
                clearTransferConfirmation();
                removal.reset();
            }
            refreshControls();
        }
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (popupOpen()) {
            var action = popup.keyPressed(event);
            if (action == TransferPopup.KeyAction.CANCEL) cancelTransfer();
            if (action == TransferPopup.KeyAction.CONFIRM) transferOwnership();
            // Nothing behind the popup sees keys; the inventory key types into its field.
            return true;
        }
        if ((search != null && search.isFocused() || transferName != null && transferName.isFocused())
                && minecraft != null
                && minecraft.options.keyInventory.isActiveAndMatches(InputConstants.getKey(event))) {
            // Inventory keys are configurable. When the focused field receives that character,
            // keep the screen open and let the matching charTyped event enter it normally.
            return true;
        }
        return super.keyPressed(event);
    }

    private Point local(MouseButtonEvent event) {
        return local(event.x(), event.y());
    }

    private Point local(double mouseX, double mouseY) {
        return new Point((int) mouseX - leftPos, (int) mouseY - topPos);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (!popupOpen()) return super.charTyped(event);
        transferName.charTyped(event);
        return true;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (popupOpen()) {
            if (transferName.isMouseOver(event.x(), event.y())) setFocused(transferName);
            popup.mouseClicked(event, doubleClick);
            return true;
        }
        if (activeScroll().mouseClicked(local(event), event.button())) {
            followScrollbar();
            return true;
        }
        if (!logOpen && event.button() == 1 && local(event).isIn(searchBox)) {
            search.setValue("");
            setFocused(search);
            return true;
        }
        boolean handled = super.mouseClicked(event, doubleClick);
        // Minecraft focuses the clicked tab after its callback opens the popup.
        if (popupOpen()) {
            setFocused(transferName);
            return true;
        }
        // A clicked button keeps keyboard focus, and focus draws the hover look, so a switch
        // stayed highlighted after the mouse left it. Only keyboard navigation should focus it.
        if (getFocused() instanceof AbstractButton) setFocused(null);
        return handled;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (popupOpen()) return true;
        if (activeScroll().mouseDragged(local(event), event.button())) {
            followScrollbar();
            return true;
        }
        return super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (popupOpen()) return popup.mouseReleased(event);
        activeScroll().mouseReleased(local(event), event.button());
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (popupOpen()) return true;
        if (activeScroll().mouseScrolled(local(mouseX, mouseY), scrollY)) {
            followScrollbar();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(graphics, mouseX, mouseY, partialTick);
        toolbar.updateBeforeRender();
        BackgroundGenerator.draw(imageWidth, imageHeight, graphics, leftPos, topPos);
        // Like AEBaseScreen: the toolbar tab is drawn over the frame's left edge.
        toolbar.drawBackgroundLayer(graphics, new Rect2i(leftPos, topPos, imageWidth, imageHeight),
                new Point(mouseX - leftPos, mouseY - topPos));
        for (var box : logOpen ? List.of(logBox, logScrollBox) : List.of(listBox, scrollBox)) {
            SecurityGui.well(graphics, style, leftPos + box.getX(), topPos + box.getY(), box.getWidth(), box.getHeight());
        }
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        int text = SecurityGui.color(style, PaletteColor.DEFAULT_TEXT_COLOR);
        int secondary = SecurityGui.secondaryColor(style);
        SecurityGui.text(graphics, font, title, 8, 6, text);
        activeScroll().draw(graphics, new Rect2i(0, 0, imageWidth, imageHeight),
                new Point(mouseX - leftPos, mouseY - topPos));

        var snapshot = menu.snapshot();
        if (snapshot == null) {
            SecurityGui.text(graphics, font, Component.translatable("screen.ae2security.loading"), 8, 17, secondary);
            SecurityGui.centeredIn(graphics, style, font, listBox, Component.translatable("screen.ae2security.loading"));
            return;
        }

        SecurityGui.networkWarning(graphics, style, font, snapshot.status(), imageWidth - 8, 6);
        int ownerWidth = imageWidth - 16;
        SecurityGui.text(graphics, font, font.plainSubstrByWidth(
                Component.translatable("screen.ae2security.owner", snapshot.ownerName()).getString(), ownerWidth),
                8, 17, secondary);

        if (logOpen) {
            SecurityGui.text(graphics, font, Component.translatable("screen.ae2security.denials"), logBox.getX() + 1,
                    logBox.getY() - 11, text);
            if (displayedDenials.isEmpty()) SecurityGui.centeredIn(graphics, style, font, logBox,
                    Component.translatable("screen.ae2security.denials.empty"));
            return;
        }

        if (players.players().isEmpty()) {
            String key = players.searching() ? "screen.ae2security.searching"
                    : !players.query().isEmpty() ? "screen.ae2security.no_players"
                    : "screen.ae2security.empty." + players.filter().name().toLowerCase(Locale.ROOT);
            SecurityGui.centeredIn(graphics, style, font, listBox, Component.translatable(key));
        }

        access.draw(graphics, players.selection(), !players.players().isEmpty(),
                lastEditWasTransfer ? null : edits.status(), popupOpen());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        boolean open = popupOpen();
        // Under the popup nothing is hovered, so nothing highlights or shows a tooltip.
        int screenMouseX = open ? -1 : mouseX;
        int screenMouseY = open ? -1 : mouseY;
        super.extractRenderState(graphics, screenMouseX, screenMouseY, partialTick);
        if (open) {
            popup.render(graphics, width, height, players.selection().name(), edits.pending(),
                    transferRequested ? edits.status() : null, mouseX, mouseY, partialTick);
        }
    }
}
