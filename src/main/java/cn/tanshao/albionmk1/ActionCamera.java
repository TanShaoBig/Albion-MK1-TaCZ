package cn.tanshao.albionmk1;

import com.tacz.guns.api.client.animation.AnimationListener;
import com.tacz.guns.api.client.animation.ObjectAnimation;
import com.tacz.guns.api.client.animation.ObjectAnimationChannel;
import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.client.model.BedrockGunModel;
import com.tacz.guns.client.model.listener.camera.CameraRotateListener;
import com.tacz.guns.util.math.MathUtil;
import net.minecraft.client.Minecraft;

/** Filter the action track before it is combined with the shoot track.
 * The world camera and the hand camera then see the same rotation. */
public final class ActionCamera implements AnimationListener {
    private final AnimationListener delegate;
    private final float[] limited = new float[3];

    private ActionCamera(AnimationListener delegate) {
        this.delegate = delegate;
    }

    public static void install(ObjectAnimation animation, BedrockGunModel model) {
        String name = animation.name;
        if (!(name.startsWith("reload_") || name.startsWith("inspect") || name.equals("draw")
                || name.equals("put_away")) || model.getNode("mk1_stock_gate") == null) return;
        for (var channels : animation.getChannels().values()) {
            for (var channel : channels) {
                if (!"camera".equals(channel.node)) continue;
                var listeners = channel.getListeners();
                for (int i = 0; i < listeners.size(); i++) {
                    var listener = listeners.get(i);
                    if (listener instanceof CameraRotateListener) listeners.set(i, new ActionCamera(listener));
                }
            }
        }
    }

    @Override public void update(float[] values, boolean blend) {
        var mc = Minecraft.getInstance();
        var p = mc.player;
        if (p == null || mc.getCameraEntity() != p || !mc.options.getCameraType().isFirstPerson()
                || !Gear.matches(p.getMainHandItem())) {
            delegate.update(values, blend);
            return;
        }
        float raw = IClientPlayerGunOperator.fromLocalPlayer(p).getClientAimingProgress(mc.getFrameTime());
        float ads = ViewDynamics.raise(p.getMainHandItem(), raw, raw);
        var profile = ads > 0 ? Optics.view(p.getMainHandItem()) : null;
        if (profile == null) {
            delegate.update(values, blend);
            return;
        }
        float zoom = profile.zoom()[Optics.zoomIndex(p.getMainHandItem(), profile)];
        float[] angles = values.length == 4 ? MathUtil.toEulerAngles(values) : values;
        float gain = SightSolver.cameraGain(angles[0], angles[1], angles[2], zoom, ads);
        for (int i = 0; i < 3; i++) limited[i] = angles[i] * gain;
        delegate.update(limited, blend);
    }

    @Override public float[] initialValue() { return delegate.initialValue(); }
    @Override public ObjectAnimationChannel.ChannelType getType() { return delegate.getType(); }
}
