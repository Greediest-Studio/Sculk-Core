package sculk.core.compatheight;

import net.minecraft.launchwrapper.IClassTransformer;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Narrow FFD adapter: retain its synchronization, saved palettes and network lifecycle. */
public final class SculkVerticalBiomeTransformer implements IClassTransformer {
    private static final String TARGET="xy177.farmersfuturedelight.common.world.biome.FFDVerticalBiomeManager";
    private static final String SAMPLER="xy177/farmersfuturedelight/common/world/biome/FFDVerticalBiomeSampler";
    private static final String HOOK="sculk/core/world/SculkVerticalBiomes";
    @Override public byte[] transform(String name,String transformedName,byte[] bytes) {
        if(bytes==null || !TARGET.equals(transformedName)) return bytes;
        ClassNode node=new ClassNode(Opcodes.ASM5);new ClassReader(bytes).accept(node,0);
        String world=null;
        for(MethodNode method:node.methods) if(method.name.equals("supported")) world=Type.getArgumentTypes(method.desc)[0].getDescriptor();
        if(world==null) throw new IllegalStateException("FFD vertical biome supported predicate missing");
        int samples=0;
        for(MethodNode method:node.methods) {
            if(method.name.equals("getBiome")) {
                String position=Type.getArgumentTypes(method.desc)[1].getDescriptor();
                String biome=Type.getReturnType(method.desc).getInternalName();
                InsnList guard=new InsnList();LabelNode below=new LabelNode();
                guard.add(new VarInsnNode(Opcodes.ALOAD,0));guard.add(new VarInsnNode(Opcodes.ALOAD,1));
                guard.add(new MethodInsnNode(Opcodes.INVOKESTATIC,HOOK,"surfaceLayer","("+world+position+")Z",false));
                guard.add(new JumpInsnNode(Opcodes.IFEQ,below));
                guard.add(new FieldInsnNode(Opcodes.GETSTATIC,biome,"NONE","L"+biome+";"));
                guard.add(new InsnNode(Opcodes.ARETURN));
                guard.add(below);guard.add(new FrameNode(Opcodes.F_SAME,0,null,0,null));
                guard.add(new VarInsnNode(Opcodes.ALOAD,0));guard.add(new VarInsnNode(Opcodes.ALOAD,1));
                guard.add(new MethodInsnNode(Opcodes.INVOKESTATIC,HOOK,"samplePosition","("+world+position+")"+position,false));
                guard.add(new VarInsnNode(Opcodes.ASTORE,1));
                method.instructions.insert(guard);
            }
            if(method.name.equals("supported")) {
                InsnList guard=new InsnList();LabelNode original=new LabelNode();
                guard.add(new VarInsnNode(Opcodes.ALOAD,0));
                guard.add(new MethodInsnNode(Opcodes.INVOKESTATIC,HOOK,"owns","("+world+")Z",false));
                guard.add(new JumpInsnNode(Opcodes.IFEQ,original));
                guard.add(new InsnNode(Opcodes.ICONST_1));guard.add(new InsnNode(Opcodes.IRETURN));
                guard.add(original);guard.add(new FrameNode(Opcodes.F_SAME,0,null,0,null));
                method.instructions.insert(guard);
            }
            for(AbstractInsnNode insn:method.instructions.toArray()) if(insn instanceof MethodInsnNode) {
                MethodInsnNode call=(MethodInsnNode)insn;
                if(call.owner.equals(SAMPLER) && call.name.equals("sampleChunk")) {
                    method.instructions.insertBefore(call,new VarInsnNode(Opcodes.ALOAD,0));
                    method.instructions.set(call,new MethodInsnNode(Opcodes.INVOKESTATIC,HOOK,"sample",
                            "(L"+SAMPLER+";II"+world+")"+Type.getReturnType(call.desc).getDescriptor(),false));
                    samples++;
                }
            }
        }
        if(samples!=2) throw new IllegalStateException("FFD vertical sampler boundary changed: "+samples);
        ClassWriter writer=new ClassWriter(ClassWriter.COMPUTE_MAXS);node.accept(writer);return writer.toByteArray();
    }
}
