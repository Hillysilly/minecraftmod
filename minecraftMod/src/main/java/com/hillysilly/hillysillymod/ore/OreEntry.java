package com.hillysilly.hillysillymod.ore;

import com.hillysilly.hillysillymod.ability.Ability;
import com.hillysilly.hillysillymod.ability.AbilityOwner;
import net.minecraft.world.item.Item;
import net.minecraftforge.registries.RegistryObject;

import java.util.List;
import java.util.Map;

/**
 * Everything one ore definition turned into.
 *
 * <p>{@code tabItems} is the whole lot in the order the creative tab shows
 * them: blocks first, then the drops, then tools, then armour. The armour and
 * weapon lists are the same items again, split the way abilities need them -
 * something worn, or something swung - so that dispatching an ability never has
 * to guess from an item's name what kind of gear it is.
 *
 * @param definition  the JSON this was built from
 * @param icon        the item that represents this ore in menus
 * @param tabItems    every item to show, block items included
 * @param armorItems  the four armour pieces, if this ore has them
 * @param weaponItems what can carry a melee ability: every tool and weapon
 *                    class this ore has, and the trident
 * @param abilities   this ore's abilities, grouped by the trigger that runs them
 */
public record OreEntry(OreDefinition definition,
                       RegistryObject<Item> icon,
                       List<RegistryObject<Item>> tabItems,
                       List<RegistryObject<Item>> armorItems,
                       List<RegistryObject<Item>> weaponItems,
                       Map<String, List<Ability>> abilities)
                       implements AbilityOwner {
    public OreEntry {
        tabItems = List.copyOf(tabItems);
        armorItems = List.copyOf(armorItems);
        weaponItems = List.copyOf(weaponItems);
        abilities = Map.copyOf(abilities);
    }

    /** This ore's abilities for one trigger, in definition order. */
    @Override
    public List<Ability> abilities(String trigger) {
        return abilities.getOrDefault(trigger, List.of());
    }
}
