package net.nebulabyte.nebula_life_steal;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;

import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.component.ComponentType;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.DamageResistantComponent;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.damage.DamageSources;
import net.minecraft.entity.damage.DamageType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;

import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.StringNbtReader;
import net.minecraft.registry.tag.DamageTypeTags;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.registry.Registry;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;

import org.apache.commons.logging.Log;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.item.Item;

import java.awt.*;
import java.util.Objects;

public class Nebula_life_steal implements ModInitializer {

    private static final Logger LOGGER = LoggerFactory.getLogger("nebulalifesteal");
    int MAX_PLAYER_HEALTH = 40;
    int MIN_PLAYER_HEALTH = 10;

    private static ItemStack GenerateHeart() {
        ItemStack heart = new ItemStack(Registries.ITEM.get(Identifier.of("minecraft:nether_star")));
        heart.set(DataComponentTypes.DAMAGE_RESISTANT, new DamageResistantComponent(DamageTypeTags.IS_FIRE));
        NbtCompound isHeart = new NbtCompound();
        isHeart.putBoolean("IsHeart", true);
        NbtComponent component = NbtComponent.of(isHeart);
        heart.set(DataComponentTypes.CUSTOM_DATA, component);
        heart.set(DataComponentTypes.ITEM_NAME, Text.literal("Heart").styled(style -> style.withColor(0xFF5555)));
        return heart;
    }

    @Override
    public void onInitialize() {

        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            dispatcher.register(
                    CommandManager.literal("withdraw")
                            .then(CommandManager.argument("number", IntegerArgumentType.integer())
                                    .executes(context -> {

                                        int hearts = IntegerArgumentType.getInteger(context, "number"); // get the number argument
                                        ServerPlayerEntity player = context.getSource().getPlayer();
                                        EntityAttributeInstance MaxHealthAttribute = player.getAttributeInstance(EntityAttributes.MAX_HEALTH);
                                        int MaxHealth = (int) Objects.requireNonNull(MaxHealthAttribute).getBaseValue();

                                        if (MaxHealth <= MIN_PLAYER_HEALTH) {
                                            context.getSource().sendFeedback(() ->
                                                    Text.literal("You don't have enough hearts to withdraw"), false);
                                        } else if (MaxHealth-hearts*2 < MIN_PLAYER_HEALTH) {
                                            ItemStack heart = GenerateHeart();
                                            heart.increment(-1+(MaxHealth/2)-5);
                                            boolean wasAdded = player.getInventory().insertStack(heart);
                                            if (wasAdded) {
                                                MaxHealthAttribute.setBaseValue(10);
                                            }
                                        } else {
                                            ItemStack heart = GenerateHeart();
                                            heart.increment(-1+hearts);
                                            boolean wasAdded = player.getInventory().insertStack(heart);
                                            if (wasAdded) {
                                                MaxHealthAttribute.setBaseValue(MaxHealth-hearts*2);
                                            }

                                        }
                                        context.getSource().sendFeedback(() ->
                                                Text.literal("Called /withdraw with number: " + hearts), false);
                                        return 1;
                                    })
                            )
            );
        });

        UseItemCallback.EVENT.register((player, world, hand) -> {
            LOGGER.info(player.toString() + world + hand);
            ItemStack stack = player.getStackInHand(hand);
            NbtCompound isHeart = new NbtCompound();
            isHeart.putBoolean("IsHeart", true);
            if (stack.getComponents().contains(DataComponentTypes.CUSTOM_DATA) && stack.isOf(Items.NETHER_STAR) && stack.get(DataComponentTypes.CUSTOM_DATA).matches(isHeart)){

                EntityAttributeInstance PlayerMaxHealthAttribute = player.getAttributeInstance(EntityAttributes.MAX_HEALTH);
                int MaxHealthOfPlayer = (int) Objects.requireNonNull(PlayerMaxHealthAttribute).getBaseValue();
                if (MaxHealthOfPlayer < MAX_PLAYER_HEALTH) {
                    stack.decrement(1);
                    PlayerMaxHealthAttribute.setBaseValue(MaxHealthOfPlayer+2);
                }

            }
            return ActionResult.PASS;
        });

        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (entity instanceof PlayerEntity deadPlayer ) {
                EntityAttributeInstance DEAD_MAX_HEALTH = deadPlayer.getAttributeInstance(EntityAttributes.MAX_HEALTH);

                int MaxHealthOfDeadPlayerAttribute = (int) Objects.requireNonNull(DEAD_MAX_HEALTH).getBaseValue();

                if (MaxHealthOfDeadPlayerAttribute <= MIN_PLAYER_HEALTH) {return;}
                DEAD_MAX_HEALTH.setBaseValue(MaxHealthOfDeadPlayerAttribute - 2);
                LOGGER.info("Player Died, reducing max health to: {}", MaxHealthOfDeadPlayerAttribute - 2);
                deadPlayer.sendMessage(Text.literal("Your max health has been reduced to: " + (MaxHealthOfDeadPlayerAttribute - 2)).formatted(Formatting.RED), false);

                if (deadPlayer.getLastAttacker() instanceof PlayerEntity attacker) {
                    EntityAttributeInstance ATTACKER_MAX_HEALTH = attacker.getAttributeInstance(EntityAttributes.MAX_HEALTH);
                    int MaxHealthOfAttackerPlayerAttribute = (int) Objects.requireNonNull(ATTACKER_MAX_HEALTH).getBaseValue();

                    attacker.sendMessage(Text.literal(("You killed " + deadPlayer.getName().toString() + " and gained a new heart. You now have ").formatted(Formatting.GREEN)), false);
                    if (MaxHealthOfAttackerPlayerAttribute < MAX_PLAYER_HEALTH) {
                        ATTACKER_MAX_HEALTH.setBaseValue(MaxHealthOfAttackerPlayerAttribute + 2);
                    }
                    else {
                        ItemStack heart = GenerateHeart();
                        boolean wasAdded = attacker.getInventory().insertStack(heart);
                        if (!wasAdded) {
                            attacker.dropItem(heart, false);

                        }
                    }
                }
                else {
                    ItemStack heart = GenerateHeart();
                    deadPlayer.dropItem(heart, false);
                    LOGGER.info("Player was killed by non-player entity");
                    // Drop heart item
                }
            }
        });
        AttackEntityCallback.EVENT.register((player, world, hand, entity, hitResult) -> {
            if (!world.isClient()) {
                Item item = player.getStackInHand(hand).getItem();
                LOGGER.info(item.toString());

            }
            return ActionResult.PASS;
        });

    }
}