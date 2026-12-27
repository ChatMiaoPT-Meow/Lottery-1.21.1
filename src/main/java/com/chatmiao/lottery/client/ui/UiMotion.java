package com.chatmiao.lottery.client.ui;

import com.atom.lib.motion.FrameTime;
import com.atom.lib.motion.SpringAnim;

import java.util.HashMap;
import java.util.Map;

/**
 * 动画工具。原则：用 AtomLib 的 {@link SpringAnim}（弹簧）做“有重量”的位移 / 选中指示，
 * 用指数趋近做悬停 / 进度这类“跟随”型过渡，用解析缓动做一次性入场；一律按真实帧时间积分，和帧率无关。
 */
public final class UiMotion {
    private UiMotion() {}

    public static float clamp01(float t) {
        return t < 0.0F ? 0.0F : Math.min(t, 1.0F);
    }

    public static float easeOutCubic(float t) {
        float u = 1.0F - clamp01(t);
        return 1.0F - u * u * u;
    }

    public static float easeInCubic(float t) {
        t = clamp01(t);
        return t * t * t;
    }

    public static float easeInOutCubic(float t) {
        t = clamp01(t);
        return t < 0.5F ? 4.0F * t * t * t : 1.0F - (float) Math.pow(-2.0F * t + 2.0F, 3.0F) / 2.0F;
    }

    /** 轻微回弹（尾部冲过 1 一点再回来），用于弹窗出现。幅度克制：s=1.1。 */
    public static float easeOutBack(float t) {
        float x = clamp01(t) - 1.0F;
        float s = 1.1F;
        return 1.0F + x * x * ((s + 1.0F) * x + s);
    }

    /**
     * 指数趋近：current 以时间常数 tauMs 趋近 target；dt 为秒。足够接近时直接吸附，不会无限拖尾。
     */
    public static float approach(float current, float target, float dt, float tauMs) {
        if (tauMs <= 0.0F) return target;
        float next = target + (current - target) * (float) Math.exp(-Math.min(dt, 0.05F) * 1000.0F / tauMs);
        return Math.abs(next - target) < 0.002F ? target : next;
    }

    /**
     * 交错入场：第 index 个元素在 t 秒时的进度（0..1，已缓动）。
     * 每个元素延迟 index * stagger 秒，自身时长 dur 秒。index 很大时上限 12，避免长列表末尾等太久。
     */
    public static float stagger(float t, int index, float stagger, float dur) {
        float local = (t - Math.min(index, 12) * stagger) / dur;
        return easeOutCubic(local);
    }

    /** 数字滚动：显示值以指数趋近真实值，至少每帧走 1，避免尾部慢吞吞。 */
    public static final class Roll {
        private double shown;
        private boolean init;

        /** 返回当前应显示的整数。target 变化会触发滚动；第一次调用直接到位。 */
        public long update(long target, float dt) {
            if (!init) {
                init = true;
                shown = target;
            }
            double diff = target - shown;
            if (Math.abs(diff) <= 0.5) {
                shown = target;
            } else {
                double step = diff * (1.0 - Math.exp(-Math.min(dt, 0.05F) * 1000.0 / 140.0));
                if (Math.abs(step) < 1.0) step = Math.signum(diff);
                shown += step;
            }
            return Math.round(shown);
        }

        public boolean rolling(long target) {
            return Math.round(shown) != target;
        }
    }

    /**
     * 按 key 管理的一组动画值。每个界面持有一个，每帧 {@link #begin} 一次。
     * key 可以是任何有稳定 equals/hashCode 的对象（字符串常量、Integer、记录……）；
     * 循环里不要用字符串拼接做 key（每帧分配垃圾），用 {@link #key(Object, int)}。
     */
    public static final class Anims {
        private static final class Slot {
            float v;
            SpringAnim spring;
        }

        private final Map<Object, Slot> slots = new HashMap<>();
        private float dt = 1.0F / 60.0F;
        private FrameTime ft = new FrameTime(1L, 0L, 1.0 / 60.0);

        public void begin(FrameTime frame) {
            this.ft = frame;
            this.dt = (float) frame.deltaSeconds();
        }

        public float dt() {
            return dt;
        }

        /** 组合 key：key(“row”, 3)。 */
        public static Object key(Object base, int index) {
            return base.hashCode() * 31 + index;
        }

        /** 悬停 / 开关类 0..1 过渡：移入快（55ms）、移出慢（130ms）。第一次出现时直接取当前目标，不会“从 0 淡入”。 */
        public float hover(Object key, boolean on) {
            Slot s = slots.get(key);
            float target = on ? 1.0F : 0.0F;
            if (s == null) {
                s = new Slot();
                s.v = target;
                slots.put(key, s);
                return target;
            }
            s.v = approach(s.v, target, dt, on ? UiTheme.HOVER_IN_MS : UiTheme.HOVER_OUT_MS);
            return s.v;
        }

        /** 通用指数趋近；第一次出现时从 initial 出发（想要“数据到来时从 0 涨上去”就传 0）。 */
        public float follow(Object key, float initial, float target, float tauMs) {
            Slot s = slots.get(key);
            if (s == null) {
                s = new Slot();
                s.v = initial;
                slots.put(key, s);
            }
            s.v = approach(s.v, target, dt, tauMs);
            return s.v;
        }

        /**
         * 弹簧：第一次出现直接吸附到 target，之后目标变化时带速度地追上去（可轻微过冲）。
         * 推荐 stiffness 260~420，dampingRatio 0.7~0.9（0.85 近似临界阻尼偏弹）。
         * 坑：SpringAnim 默认的静止阈值是 0.09，对 0..1 的值太粗，所以这里显式给 0.002 / 0.05。
         */
        public float spring(Object key, float target, float stiffness, float dampingRatio) {
            Slot s = slots.get(key);
            if (s == null) {
                s = new Slot();
                slots.put(key, s);
            }
            if (s.spring == null) {
                s.spring = new SpringAnim(stiffness, dampingRatio, 0.002F, 0.05F);
                s.spring.snapTo(target);
                return target;
            }
            s.spring.setTarget(target);
            s.spring.update(ft, true);
            return s.spring.value();
        }

        /** 强制把某个值放到位（切换内容时用，避免从旧位置滑过去）。 */
        public void snap(Object key, float value) {
            Slot s = slots.get(key);
            if (s == null) {
                s = new Slot();
                slots.put(key, s);
            }
            s.v = value;
            if (s.spring != null) s.spring.snapTo(value);
        }

        public void clear() {
            slots.clear();
        }
    }
}
