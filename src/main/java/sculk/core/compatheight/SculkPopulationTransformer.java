package sculk.core.compatheight;

import net.minecraft.launchwrapper.IClassTransformer;
import org.apache.logging.log4j.LogManager;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** Optional first-packet guard; leaves another loader's unsupported layout intact. */
public final class SculkPopulationTransformer implements IClassTransformer {
    private static final String TARGET = "net.minecraft.server.management.PlayerChunkMapEntry";
    private static final String HOOK = "sculk/core/world/SculkPopulation";

    @Override public byte[] transform(String name, String transformedName, byte[] bytes) {
        if (bytes == null || !TARGET.equals(name) && !TARGET.equals(transformedName)) return bytes;
        try {
            return patch(bytes);
        } catch (RuntimeException | LinkageError failure) {
            LogManager.getLogger("Sculk Core Population").warn(
                    "Skipping optional first-packet decoration guard; keeping the original chunk sender", failure);
            return bytes;
        }
    }

    private static byte[] patch(byte[] bytes) {
        ClassNode node = new ClassNode(Opcodes.ASM5);
        new ClassReader(bytes).accept(node, 0);
        MethodNode sender = null;
        for (MethodNode method : node.methods) {
            if (!("sendToPlayers".equals(method.name) || "func_187272_b".equals(method.name) || "b".equals(method.name))
                    || !"()Z".equals(method.desc) || (method.access & Opcodes.ACC_STATIC) != 0) continue;
            if (sender != null) return unsupported(bytes, "ambiguous first-send methods");
            sender = method;
            for (AbstractInsnNode instruction : method.instructions.toArray()) {
                if (instruction instanceof MethodInsnNode && HOOK.equals(((MethodInsnNode) instruction).owner)) return bytes;
            }
        }
        if (sender == null) return unsupported(bytes, "first-send method unavailable");
        FieldNode chunk = field(node, new String[]{"chunk", "field_187286_f", "f"}, false);
        FieldNode sent = field(node, new String[]{"sentToPlayers", "field_187290_j", "j"}, true);
        if (chunk == null || sent == null) return unsupported(bytes, "chunk or sent-state field unavailable");

        // Do not replace Chunk.isPopulated: loaders and Mixins can redirect or
        // remove that call. Guard the sender itself and then execute its whole
        // existing body, including all original terrain/light/loader checks.
        LabelNode original = new LabelNode();
        InsnList guard = new InsnList();
        guard.add(new VarInsnNode(Opcodes.ALOAD, 0));
        guard.add(new FieldInsnNode(Opcodes.GETFIELD, node.name, sent.name, sent.desc));
        guard.add(new JumpInsnNode(Opcodes.IFNE, original));
        guard.add(new VarInsnNode(Opcodes.ALOAD, 0));
        guard.add(new FieldInsnNode(Opcodes.GETFIELD, node.name, chunk.name, chunk.desc));
        guard.add(new MethodInsnNode(Opcodes.INVOKESTATIC, HOOK, "readyToSend", "(" + chunk.desc + ")Z", false));
        guard.add(new JumpInsnNode(Opcodes.IFNE, original));
        guard.add(new InsnNode(Opcodes.ICONST_0));
        guard.add(new InsnNode(Opcodes.IRETURN));
        guard.add(original);
        guard.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
        sender.instructions.insert(guard);
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        node.accept(writer);
        LogManager.getLogger("Sculk Core Population").info("Enabled first-packet decoration guard on {}", sender.name);
        return writer.toByteArray();
    }

    private static FieldNode field(ClassNode node, String[] names, boolean bool) {
        for (String name : names) for (FieldNode field : node.fields)
            if (name.equals(field.name) && (field.access & Opcodes.ACC_STATIC) == 0
                    && (bool ? "Z".equals(field.desc) : "Lnet/minecraft/world/chunk/Chunk;".equals(field.desc)
                            || "Laxw;".equals(field.desc))) return field;
        return null;
    }

    private static byte[] unsupported(byte[] bytes, String reason) {
        LogManager.getLogger("Sculk Core Population").warn(
                "Skipping optional first-packet decoration guard ({}); retaining chunk sender and deferred decoration", reason);
        return bytes;
    }
}
