package com.hillysilly.hillysillymod.ore;

import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

/** The clink an ore's armour makes when it is put on. */
public enum EquipSound {
    LEATHER(SoundEvents.ARMOR_EQUIP_LEATHER),
    CHAINMAIL(SoundEvents.ARMOR_EQUIP_CHAIN),
    IRON(SoundEvents.ARMOR_EQUIP_IRON),
    GOLD(SoundEvents.ARMOR_EQUIP_GOLD),
    DIAMOND(SoundEvents.ARMOR_EQUIP_DIAMOND),
    NETHERITE(SoundEvents.ARMOR_EQUIP_NETHERITE),
    TURTLE(SoundEvents.ARMOR_EQUIP_TURTLE),
    GENERIC(SoundEvents.ARMOR_EQUIP_GENERIC);

    private final Holder<SoundEvent> sound;

    EquipSound(Holder<SoundEvent> sound) {
        this.sound = sound;
    }

    public Holder<SoundEvent> sound() {
        return this.sound;
    }

    public static EquipSound byName(String source, String name) {
        for (EquipSound sound : values()) {
            if (sound.name().equalsIgnoreCase(name)) {
                return sound;
            }
        }
        throw new OreDefinition.MalformedException(
            source + ": unknown equip sound \"" + name + "\"");
    }
}
