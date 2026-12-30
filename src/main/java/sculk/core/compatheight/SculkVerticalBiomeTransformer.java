package sculk.core.compatheight;

import net.minecraft.launchwrapper.IClassTransformer;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Connect Core's world to FFD's palette lifecycle and natural biome queries. */
public final class SculkVerticalBiomeTransformer implements IClassTransformer {
    private static final String TARGET="xy177.farmersfuturedelight.common.world.biome.FFDVerticalBiomeManager";
    private static final String HOOK="sculk/core/world/SculkVerticalBiomes";

    @Override public byte[] transform(String name,String transformedName,byte[] bytes) {
        if(bytes==null || !TARGET.equals(transformedName)) return bytes;
        ClassNode node=new ClassNode(Opcodes.ASM5);
        new ClassReader(bytes).accept(node,0);
        int hooks=0;
        for(MethodNode method:node.methods) {
            Type[] args=Type.getArgumentTypes(method.desc);
            if(method.name.equals("supported") && args.length==1) {
                InsnList code=guard(args[0]);
                code.add(new InsnNode(Opcodes.ICONST_1));
                insert(method,code,Opcodes.IRETURN);
                hooks++;
            } else if(method.name.equals("getOrGenerate") && args.length==3) {
                delegate(method,args,"palette");
                hooks++;
            } else if(method.name.equals("rawBiome") && args.length==4) {
                delegate(method,args,"rawBiome");
                hooks++;
            } else if(method.name.equals("getNaturalBiome") && args.length==3) {
                InsnList code=guard(args[0]);
                code.add(new VarInsnNode(Opcodes.ALOAD,0));
                code.add(new VarInsnNode(Opcodes.ALOAD,1));
                code.add(new MethodInsnNode(Opcodes.INVOKESTATIC,HOOK,"samplePosition",
                        Type.getMethodDescriptor(args[1],args[0],args[1]),false));
                code.add(new InsnNode(Opcodes.DUP));
                LabelNode sample=new LabelNode();
                code.add(new JumpInsnNode(Opcodes.IFNONNULL,sample));
                code.add(new InsnNode(Opcodes.POP));
                Type biome=Type.getReturnType(method.desc);
                code.add(new FieldInsnNode(Opcodes.GETSTATIC,biome.getInternalName(),"NONE",biome.getDescriptor()));
                code.add(new InsnNode(Opcodes.ARETURN));
                code.add(sample);
                code.add(new FrameNode(Opcodes.F_SAME1,0,null,1,new Object[]{args[1].getInternalName()}));
                code.add(new VarInsnNode(Opcodes.ASTORE,1));
                insert(method,code,-1);
                hooks++;
            }
        }
        if(hooks!=4) throw new IllegalStateException("Sculk Core requires FFD 1.8.3's vertical biome manager");
        ClassWriter writer=new ClassWriter(ClassWriter.COMPUTE_MAXS);
        node.accept(writer);
        return writer.toByteArray();
    }

    private static InsnList guard(Type world) {
        InsnList code=new InsnList();
        code.add(new VarInsnNode(Opcodes.ALOAD,0));
        code.add(new MethodInsnNode(Opcodes.INVOKESTATIC,HOOK,"owns","("+world.getDescriptor()+")Z",false));
        return code;
    }

    private static void delegate(MethodNode method,Type[] args,String hook) {
        InsnList code=guard(args[0]);
        code.add(new VarInsnNode(Opcodes.ALOAD,0));
        for(int i=1;i<args.length;i++) code.add(new VarInsnNode(Opcodes.ILOAD,i));
        code.add(new MethodInsnNode(Opcodes.INVOKESTATIC,HOOK,hook,method.desc,false));
        insert(method,code,Opcodes.ARETURN);
    }

    private static void insert(MethodNode method,InsnList code,int returnOpcode) {
        LabelNode original=new LabelNode();
        code.insert(code.getFirst().getNext(),new JumpInsnNode(Opcodes.IFEQ,original));
        if(returnOpcode!=-1) code.add(new InsnNode(returnOpcode));
        code.add(original);
        code.add(new FrameNode(Opcodes.F_SAME,0,null,0,null));
        method.instructions.insert(code);
    }
}
