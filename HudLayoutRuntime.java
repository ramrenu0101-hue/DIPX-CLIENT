package com.dipx.client.gui;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.io.IOException;
import java.nio.file.Path;
/** Runtime bridge for the pure, normalized HUD layout model. */
public final class HudLayoutRuntime {
 private static final Logger LOGGER=LoggerFactory.getLogger("DIPX/HUD");
 private static final HudLayoutStore STORE=new HudLayoutStore();
 private static boolean loaded;
 public record View(int x,int y,double scale,int width,int height) {}
 private HudLayoutRuntime() {}
 private static Path file(){String override=System.getProperty("dipx.smoke.configDir");Path dir=override==null||override.isBlank()?FabricLoader.getInstance().getConfigDir():Path.of(override);return dir.resolve("dipx-hud-layout.properties");}
 private static synchronized void ensureLoaded(){if(loaded)return;loaded=true;try{STORE.load(file());}catch(IOException|RuntimeException error){LOGGER.warn("Could not load HUD layout; using default placement",error);}}
 public static synchronized View current(int sw,int sh){ensureLoaded();sw=Math.max(1,sw);sh=Math.max(1,sh);HudLayoutStore.Placement p=STORE.get("main");int w=Math.max(1,(int)Math.round(236*p.scale())),h=Math.max(1,(int)Math.round(244*p.scale()));int x=(int)Math.round(p.x()*sw),y=(int)Math.round(p.y()*sh);x=Math.max(0,Math.min(Math.max(0,sw-w),x));y=Math.max(0,Math.min(Math.max(0,sh-h),y));return new View(x,y,p.scale(),w,h);}
 public static synchronized View drag(double dx,double dy,int sw,int sh){ensureLoaded();View before=current(sw,sh);STORE.dragWithin("main",dx,dy,Math.max(1,sw),Math.max(1,sh),before.width(),before.height());return current(sw,sh);}
 public static synchronized View resize(double d,int sw,int sh){ensureLoaded();STORE.resize("main",d);View resized=current(sw,sh);STORE.fitToViewport("main",Math.max(1,sw),Math.max(1,sh),resized.width(),resized.height());return current(sw,sh);}
 public static synchronized View reset(int sw,int sh){ensureLoaded();STORE.set("main",new HudLayoutStore.Placement(.02,.02,1));return current(sw,sh);}
 public static synchronized boolean save(){ensureLoaded();try{STORE.save(file());return true;}catch(IOException|RuntimeException e){LOGGER.warn("Could not save HUD layout",e);return false;}}
}
