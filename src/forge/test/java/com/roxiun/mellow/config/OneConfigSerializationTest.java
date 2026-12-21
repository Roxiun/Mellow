package com.roxiun.mellow.config;

import java.io.InputStream;
import org.junit.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.Opcodes;
import static org.junit.Assert.*;

/**
 * Guards against OneConfig v0 Gson crashes when loading saved configs.
 * OneConfig v0 builds Gson with excludeFieldsWithModifiers(TRANSIENT) only, so any non-transient
 * static final field on MellowOneConfig or its @HUD classes fails deserialization with IllegalAccessException.
 */
public class OneConfigSerializationTest {

    private static final String[] SERIALIZED_CLASSES = {
        "com/roxiun/mellow/config/MellowOneConfig.class",
        "com/roxiun/mellow/hud/BedwarsCounterHUD.class",
        "com/roxiun/mellow/hud/DiamondCounterHUD.class",
        "com/roxiun/mellow/hud/EmeraldCounterHUD.class",
        "com/roxiun/mellow/hud/BedwarsUpgradesTrapsHUD.class"
    };

    @Test
    public void oneConfigSerializedClassesHaveNoNonTransientStaticFinalFields() throws Exception {
        ClassLoader loader = OneConfigSerializationTest.class.getClassLoader();
        for (String resource : SERIALIZED_CLASSES) {
            try (InputStream in = loader.getResourceAsStream(resource)) {
                assertNotNull("Missing compiled class " + resource, in);
                new ClassReader(in).accept(new ClassVisitor(Opcodes.ASM5) {
                    @Override
                    public FieldVisitor visitField(int access, String name, String desc, String sig, Object value) {
                        boolean isTransient = (access & Opcodes.ACC_TRANSIENT) != 0;
                        boolean isSynthetic = (access & Opcodes.ACC_SYNTHETIC) != 0;
                        boolean isStatic = (access & Opcodes.ACC_STATIC) != 0;
                        boolean isFinal = (access & Opcodes.ACC_FINAL) != 0;
                        if (!isTransient && !isSynthetic) {
                            assertFalse(
                                "Non-transient static final field breaks OneConfig v0 Gson load: " + resource + "#" + name,
                                isStatic && isFinal
                            );
                        }
                        return null;
                    }
                }, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            }
        }
    }
}
