package pl.farmbot;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.block.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.item.Items;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.*;
import org.lwjgl.glfw.GLFW;

public class WheatBot implements ClientModInitializer {
    static BlockPos a,b,chest,target;
    static boolean running=false;
    static int phase=0, delay=0, slot=0;
    static KeyBinding menu,toggle,corner1,corner2,box;
    static MinecraftClient c;
    static KeyBinding key(String name,int code) {
        return KeyBindingHelper.registerKeyBinding(new KeyBinding(name,InputUtil.Type.KEYSYM,code,KeyBinding.Category.MISC));
    }
    public void onInitializeClient() {
        menu=key("Menu bota pszenicy",GLFW.GLFW_KEY_F8);
        toggle=key("Start/Stop bota",GLFW.GLFW_KEY_F9);
        corner1=key("Pierwszy narożnik",GLFW.GLFW_KEY_INSERT);
        corner2=key("Drugi narożnik",GLFW.GLFW_KEY_HOME);
        box=key("Wybierz skrzynię",GLFW.GLFW_KEY_END);
        ClientTickEvents.END_CLIENT_TICK.register(client->{
            c=client;
            if(c.player==null || c.world==null)return;
            while(menu.wasPressed()){ stop(); c.setScreen(new Menu()); }
            while(toggle.wasPressed()){
                if(running)stop();
                else if(a!=null && b!=null && chest!=null){running=true;phase=0;msg("Bot wystartował");}
                else msg("Najpierw wybierz dwa narożniki i skrzynię");
            }
            while(corner1.wasPressed())a=look();
            while(corner2.wasPressed())b=look();
            while(box.wasPressed())chest=look();
            if(running && c.currentScreen==null || running && phase==5) tick();
        });
    }
    static void msg(String s){c.player.sendMessage(Text.literal(s),false);}
    static BlockPos look(){
        if(c.crosshairTarget instanceof BlockHitResult h){msg("Wybrano: "+h.getBlockPos().toShortString());return h.getBlockPos();}
        msg("Celuj w blok");return null;
    }
    static void stop(){running=false;if(c!=null)c.options.forwardKey.setPressed(false);phase=0;}
    static boolean inside(BlockPos p){
        return p.getX()>=Math.min(a.getX(),b.getX()) && p.getX()<=Math.max(a.getX(),b.getX()) &&
               p.getZ()>=Math.min(a.getZ(),b.getZ()) && p.getZ()<=Math.max(a.getZ(),b.getZ()) &&
               Math.abs(p.getY()-a.getY())<=1;
    }
    static BlockPos find(boolean mature){
        BlockPos best=null;double dist=Double.MAX_VALUE;
        for(int x=Math.min(a.getX(),b.getX());x<=Math.max(a.getX(),b.getX());x++)
        for(int z=Math.min(a.getZ(),b.getZ());z<=Math.max(a.getZ(),b.getZ());z++)
        for(int y=a.getY()-1;y<=a.getY()+1;y++){
            BlockPos p=new BlockPos(x,y,z);
            var state=c.world.getBlockState(p);
            boolean ok=mature ? state.getBlock() instanceof WheatBlock && state.get(WheatBlock.AGE)==7 :
                state.isAir() && c.world.getBlockState(p.down()).getBlock() instanceof FarmlandBlock;
            double d=c.player.squaredDistanceTo(p.toCenterPos());
            if(ok && d<dist){best=p;dist=d;}
        }
        return best;
    }
    static int hotbar(){
        for(int i=0;i<9;i++)if(c.player.getInventory().getStack(i).isOf(Items.WHEAT_SEEDS))return i;
        return -1;
    }
    static void walk(BlockPos p){
        double dx=p.getX()+.5-c.player.getX(), dz=p.getZ()+.5-c.player.getZ();
        double distance=Math.sqrt(dx*dx+dz*dz);
        c.player.setYaw((float)Math.toDegrees(Math.atan2(-dx,dz)));
        c.player.setPitch((float)-Math.toDegrees(Math.atan2(p.getY()+.5-c.player.getEyeY(),distance)));
        c.options.forwardKey.setPressed(distance>3);
    }
    static BlockHitResult hit(BlockPos p){
        return new BlockHitResult(p.toCenterPos(),Direction.UP,p,false);
    }
    static void tick(){
        if(delay>0){delay--;return;}
        if(phase==0){target=find(true);if(target!=null)phase=1;else phase=2;}
        else if(phase==2){
            target=find(false);
            if(target!=null && hotbar()>=0)phase=3;
            else {phase=4;target=chest;}
        }
        else if(phase==1 || phase==3){
            if(!inside(target)){stop();return;}
            walk(target);
            if(c.player.squaredDistanceTo(target.toCenterPos())>16)return;
            c.options.forwardKey.setPressed(false);
            if(phase==1)c.interactionManager.attackBlock(target,Direction.UP);
            else{
                int h=hotbar();
                if(h<0){phase=4;target=chest;return;}
                c.player.getInventory().setSelectedSlot(h);
                c.interactionManager.interactBlock(c.player,Hand.MAIN_HAND,hit(target.down()));
            }
            delay=12;phase=phase==1?0:2;
        }
        else if(phase==4){
            walk(chest);
            if(c.player.squaredDistanceTo(chest.toCenterPos())>16)return;
            c.options.forwardKey.setPressed(false);
            c.interactionManager.interactBlock(c.player,Hand.MAIN_HAND,hit(chest));
            phase=5;delay=15;
        }
        else if(phase==5){
            if(c.player.currentScreenHandler==c.player.playerScreenHandler){
                if(c.currentScreen==null){phase=4;delay=40;}return;
            }
            var h=c.player.currentScreenHandler;
            int container=h.slots.size()-36;
            for(int i=container;i<h.slots.size();i++){
                if(h.slots.get(i).getStack().isOf(Items.WHEAT)){
                    c.interactionManager.clickSlot(h.syncId,i,0,SlotActionType.QUICK_MOVE,c.player);
                    delay=5;return;
                }
            }
            c.player.closeHandledScreen();phase=0;delay=100;
        }
    }
    static class Menu extends Screen{
        Menu(){super(Text.literal("Bot pszenicy"));}
        protected void init(){
            addDrawableChild(ButtonWidget.builder(Text.literal("START / STOP"),x->{
                if(running)stop();else if(a!=null&&b!=null&&chest!=null){running=true;phase=0;}
                else msg("Wybierz narożniki i skrzynię");
                close();
            }).dimensions(width/2-100,height/2,200,20).build());
            addDrawableChild(ButtonWidget.builder(Text.literal("Zamknij"),x->close()).dimensions(width/2-100,height/2+25,200,20).build());
        }
        public void render(DrawContext d,int x,int y,float delta){
            super.render(d,x,y,delta);
            d.drawCenteredTextWithShadow(textRenderer,title,width/2,height/2-85,0xffffff);
            d.drawCenteredTextWithShadow(textRenderer,"INSERT / HOME: narożniki pola",width/2,height/2-60,0xffffff);
            d.drawCenteredTextWithShadow(textRenderer,"END: skrzynia | F9: start/stop",width/2,height/2-45,0xffffff);
            String size=a==null||b==null?"Nie wybrano":(Math.abs(a.getX()-b.getX())+1)+" x "+(Math.abs(a.getZ()-b.getZ())+1);
            d.drawCenteredTextWithShadow(textRenderer,"Rozmiar pola: "+size,width/2,height/2-25,0xffffff);
            d.drawCenteredTextWithShadow(textRenderer,"Skrzynia: "+(chest==null?"brak":chest.toShortString()),width/2,height/2-10,0xffffff);
        }
    }
}
