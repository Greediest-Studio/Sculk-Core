package sculk.core.compatheight;

import net.minecraft.launchwrapper.IClassTransformer;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Gate known vanilla underground features, including FFD's backported geodes.
 * World is taken from each invocation; no global FFD configuration is changed.
 */
public final class SculkUndergroundTransformer implements IClassTransformer {
    @Override public byte[] transform(String name,String transformed,byte[] bytes) {
        if(bytes==null)return null;
        if("net.minecraft.world.gen.MapGenBase".equals(transformed))return structures(bytes,false);
        if("net.minecraft.world.gen.structure.MapGenStructure".equals(transformed))return structures(bytes,true);
        boolean geode="xy177.farmersfuturedelight.common.worldgen.WorldGenLegacyAmethystGeodes".equals(transformed);
        boolean dungeon="net.minecraft.world.gen.feature.WorldGenDungeons".equals(transformed);
        boolean fossil="net.minecraft.world.gen.feature.WorldGenFossils".equals(transformed);
        if(!geode&&!dungeon&&!fossil)return bytes;
        ClassNode node=new ClassNode(Opcodes.ASM5);new ClassReader(bytes).accept(node,0);int found=0;
        for(MethodNode method:node.methods){
            Type[] args=Type.getArgumentTypes(method.desc);Type result=Type.getReturnType(method.desc);
            if(!(method.name.equals("generate")||method.name.equals("func_180709_b")||method.name.equals("b"))||args.length!=3)continue;
            if(!args[0].getDescriptor().equals("Lnet/minecraft/world/World;")&&!args[0].getDescriptor().equals("Lamu;"))continue;
            if(result.getSort()!=(geode?Type.VOID:Type.BOOLEAN))continue;
            InsnList guard=new InsnList();LabelNode original=new LabelNode();
            guard.add(new VarInsnNode(Opcodes.ALOAD,(method.access&Opcodes.ACC_STATIC)==0?1:0));
            guard.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"sculk/core/world/SculkUndergroundPolicy","suppressNativeStructures","("+args[0].getDescriptor()+")Z",false));
            guard.add(new JumpInsnNode(Opcodes.IFEQ,original));
            if(!geode)guard.add(new InsnNode(Opcodes.ICONST_0));
            guard.add(new InsnNode(geode?Opcodes.RETURN:Opcodes.IRETURN));
            guard.add(original);guard.add(new FrameNode(Opcodes.F_SAME,0,null,0,null));method.instructions.insert(guard);found++;
        }
        if(found!=1)throw new IllegalStateException("Missing underground feature entry: "+transformed+" ("+found+")");
        ClassWriter writer=new ClassWriter(ClassWriter.COMPUTE_MAXS);node.accept(writer);return writer.toByteArray();
    }
    private static byte[] structures(byte[] bytes,boolean placement){
        ClassNode node=new ClassNode(Opcodes.ASM5);new ClassReader(bytes).accept(node,0);int found=0;
        for(MethodNode method:node.methods){
            Type[] args=Type.getArgumentTypes(method.desc);Type result=Type.getReturnType(method.desc);
            if((method.access&(Opcodes.ACC_STATIC|Opcodes.ACC_ABSTRACT))!=0||args.length!=(placement?3:4))continue;
            if(!args[0].getDescriptor().equals("Lnet/minecraft/world/World;")&&!args[0].getDescriptor().equals("Lamu;"))continue;
            if(placement){
                if(!(method.name.equals("generateStructure")||method.name.equals("func_175794_a")||method.name.equals("a"))||result.getSort()!=Type.BOOLEAN)continue;
            }else if(!(method.name.equals("generate")||method.name.equals("func_186125_a")||method.name.equals("a"))||result.getSort()!=Type.VOID)continue;
            InsnList guard=new InsnList();LabelNode original=new LabelNode();
            guard.add(new VarInsnNode(Opcodes.ALOAD,1));guard.add(new VarInsnNode(Opcodes.ALOAD,0));
            guard.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"sculk/core/world/SculkUndergroundPolicy","suppressNativeGenerator","("+args[0].getDescriptor()+"Ljava/lang/Object;)Z",false));
            guard.add(new JumpInsnNode(Opcodes.IFEQ,original));
            if(placement)guard.add(new InsnNode(Opcodes.ICONST_0));
            guard.add(new InsnNode(placement?Opcodes.IRETURN:Opcodes.RETURN));
            guard.add(original);guard.add(new FrameNode(Opcodes.F_SAME,0,null,0,null));method.instructions.insert(guard);found++;
        }
        if(found!=1)throw new IllegalStateException("Missing native structure guard in "+node.name+": "+found);
        ClassWriter writer=new ClassWriter(ClassWriter.COMPUTE_MAXS);node.accept(writer);return writer.toByteArray();
    }
}
