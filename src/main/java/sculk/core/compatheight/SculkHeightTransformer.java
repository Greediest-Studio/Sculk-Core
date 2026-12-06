package sculk.core.compatheight;

import net.minecraft.launchwrapper.IClassTransformer;
import org.apache.logging.log4j.LogManager;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

/** Selects the AS provider's extended or vanilla storage/rendering path from its configuration. */
public final class SculkHeightTransformer implements IClassTransformer {
    private static final String TARGET = "xy177.farmersfuturedelight.core.FFDHeightHooks";
    private static final String PROVIDER = "sculk.core.world.SculkWorldProvider";
    private static final String GUARD = "sculkcore$isSculkWorld";
    private static final String SETTINGS = "sculk/core/compatheight/SculkHeightSettings";

    @Override public byte[] transform(String name, String transformedName, byte[] basicClass) {
        if (basicClass == null || !TARGET.equals(name) && !TARGET.equals(transformedName)) return basicClass;
        ClassNode node = new ClassNode(Opcodes.ASM5);
        new ClassReader(basicClass).accept(node, 0);
        for (MethodNode method : node.methods) if (GUARD.equals(method.name)) return basicClass;

        MethodNode overworld = null;
        for (MethodNode method : node.methods) if ("isOverworld".equals(method.name)) {
            Type[] arguments = Type.getArgumentTypes(method.desc);
            if (arguments.length == 1 && arguments[0].getSort() == Type.OBJECT
                    && Type.getReturnType(method.desc).equals(Type.BOOLEAN_TYPE)) overworld = method;
        }
        require(overworld != null, "FFDHeightHooks.isOverworld(World) is unavailable");
        FieldInsnNode provider = null;
        for (AbstractInsnNode instruction = overworld.instructions.getFirst(); instruction != null; instruction = instruction.getNext())
            if (instruction instanceof FieldInsnNode && instruction.getOpcode() == Opcodes.GETFIELD) {
                FieldInsnNode field = (FieldInsnNode) instruction;
                if (Type.getType(field.desc).getSort() == Type.OBJECT) { provider = field; break; }
            }
        require(provider != null, "FFDHeightHooks world-provider access changed");

        String descriptor = overworld.desc;
        int patched = 0, storagePatched = 0;
        for (MethodNode method : node.methods) {
            if (("isExtended".equals(method.name) || "usesExtendedHeight".equals(method.name)) && descriptor.equals(method.desc)) {
                require((method.access & Opcodes.ACC_STATIC) != 0, "FFD height predicate must be static");
                LabelNode original = new LabelNode();
                InsnList guard = new InsnList();
                guard.add(new VarInsnNode(Opcodes.ALOAD, 0));
                guard.add(new MethodInsnNode(Opcodes.INVOKESTATIC, node.name, GUARD, descriptor, false));
                guard.add(new JumpInsnNode(Opcodes.IFEQ, original));
                // An AS provider is explicitly vanilla-height when enabled,
                // even if its WorldInfo carries a modern Overworld world type.
                guard.add(new FieldInsnNode(Opcodes.GETSTATIC, SETTINGS, "LEGACY_HEIGHT_MODE", "Z"));
                guard.add(new InsnNode(Opcodes.ICONST_1)); guard.add(new InsnNode(Opcodes.IXOR));
                guard.add(new InsnNode(Opcodes.IRETURN));
                original(guard, original);
                method.instructions.insert(guard);
                patched++;
            } else if ("usesDepthsUpdateHeight".equals(method.name) && descriptor.equals(method.desc)) {
                LabelNode original = new LabelNode();
                InsnList guard = legacyGuard(node.name, descriptor, 0, original);
                guard.add(new InsnNode(Opcodes.ICONST_0)); guard.add(new InsnNode(Opcodes.IRETURN));
                original(guard, original);
                method.instructions.insert(guard);
            } else if (method.desc.equals("(I" + Type.getArgumentTypes(descriptor)[0].getDescriptor() + ")I")) {
                if (!("storageIndex".equals(method.name) || "sectionYForStorageIndex".equals(method.name))) continue;
                LabelNode original = new LabelNode();
                InsnList guard = legacyGuard(node.name, descriptor, 1, original);
                if ("storageIndex".equals(method.name)) {
                    LabelNode invalid = new LabelNode();
                    guard.add(new VarInsnNode(Opcodes.ILOAD, 0)); guard.add(new JumpInsnNode(Opcodes.IFLT, invalid));
                    guard.add(new VarInsnNode(Opcodes.ILOAD, 0)); guard.add(new IntInsnNode(Opcodes.SIPUSH, 256));
                    guard.add(new JumpInsnNode(Opcodes.IF_ICMPGE, invalid));
                    guard.add(new VarInsnNode(Opcodes.ILOAD, 0)); guard.add(new InsnNode(Opcodes.ICONST_4));
                    guard.add(new InsnNode(Opcodes.ISHR)); guard.add(new InsnNode(Opcodes.IRETURN));
                    original(guard, invalid);
                    guard.add(new InsnNode(Opcodes.ICONST_M1)); guard.add(new InsnNode(Opcodes.IRETURN));
                } else {
                    guard.add(new VarInsnNode(Opcodes.ILOAD, 0)); guard.add(new InsnNode(Opcodes.IRETURN));
                }
                original(guard, original);
                method.instructions.insert(guard);
                storagePatched++;
            }
        }
        require(patched == 2, "Expected two FFD world-height predicates; found " + patched);
        require(storagePatched == 2, "Expected both FFD section-index mappings; found " + storagePatched);
        node.methods.add(providerGuard(descriptor, provider));
        // Keep existing stack-map frames. COMPUTE_FRAMES would resolve Minecraft
        // classes during coremod bootstrap, before Forge has remapped them.
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        node.accept(writer);
        LogManager.getLogger("Sculk Core Height Core").info(
                "Enabled configurable AS height: modern -64..319 / 24 sections, legacy 0..255 / 16 sections for {}", PROVIDER);
        return writer.toByteArray();
    }

    private static InsnList legacyGuard(String owner, String descriptor, int worldLocal, LabelNode original) {
        InsnList guard = new InsnList();
        guard.add(new VarInsnNode(Opcodes.ALOAD, worldLocal));
        guard.add(new MethodInsnNode(Opcodes.INVOKESTATIC, owner, GUARD, descriptor, false));
        guard.add(new JumpInsnNode(Opcodes.IFEQ, original));
        guard.add(new FieldInsnNode(Opcodes.GETSTATIC, SETTINGS, "LEGACY_HEIGHT_MODE", "Z"));
        guard.add(new JumpInsnNode(Opcodes.IFEQ, original));
        return guard;
    }
    private static void original(InsnList instructions, LabelNode label) {
        instructions.add(label);
        instructions.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
    }

    private static MethodNode providerGuard(String descriptor, FieldInsnNode provider) {
        MethodNode method = new MethodNode(Opcodes.ASM5, Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC | Opcodes.ACC_SYNTHETIC,
                GUARD, descriptor, null, null);
        LabelNode no = new LabelNode();
        method.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
        method.instructions.add(new JumpInsnNode(Opcodes.IFNULL, no));
        method.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
        method.instructions.add(new FieldInsnNode(Opcodes.GETFIELD, provider.owner, provider.name, provider.desc));
        method.instructions.add(new JumpInsnNode(Opcodes.IFNULL, no));
        method.instructions.add(new LdcInsnNode(PROVIDER));
        method.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
        method.instructions.add(new FieldInsnNode(Opcodes.GETFIELD, provider.owner, provider.name, provider.desc));
        method.instructions.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Object", "getClass", "()Ljava/lang/Class;", false));
        method.instructions.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Class", "getName", "()Ljava/lang/String;", false));
        method.instructions.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/String", "equals", "(Ljava/lang/Object;)Z", false));
        method.instructions.add(new InsnNode(Opcodes.IRETURN));
        method.instructions.add(no); method.instructions.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
        method.instructions.add(new InsnNode(Opcodes.ICONST_0)); method.instructions.add(new InsnNode(Opcodes.IRETURN));
        return method;
    }
    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException("Sculk Core height compatibility: " + message);
    }
}
