-- Use the installed TaCZ state machine, keeping all changes local to this pack.
local base = require("tacz_default_state_machine_v2")
local idle = setmetatable({}, {__index = base.main_track_states.idle})
local inspect = setmetatable({}, {__index = base.main_track_states.inspect})
local main = setmetatable({idle = idle, inspect = inspect}, {__index = base.main_track_states})
local M = setmetatable({main_track_states = main}, {__index = base})

function idle.transition(self, ctx, input)
    if input == INPUT_RELOAD then
        local empty = not ctx:hasBulletInBarrel() and ctx:getAmmoCount() <= 0
        local name = empty and "reload_empty" or "reload_tactical"
        if ctx:getMagExtentLevel() > 0 then
            local mag = ctx:getAttachment("EXTENDED_MAG")
            if string.sub(mag, 1, 11) == "albion_mk1:" then
                name = name .. "_" .. string.sub(mag, 12)
            end
        end
        ctx:runAnimation(name, ctx:getTrack(base.STATIC_TRACK_LINE, base.MAIN_TRACK),
                         false, PLAY_ONCE_STOP, 0.15)
        return self.main_track_states.idle
    end
    return base.main_track_states.idle.transition(self, ctx, input)
end

-- Keep the outgoing pose available to TaCZ's crossfade. The default exit
-- stops the main track immediately, including when it is changing to reload.
function inspect.exit(self, ctx)
    ctx:setShouldHideCrossHair(false)
end

function inspect.transition(self, ctx, input)
    if input == INPUT_RELOAD or input == INPUT_PUT_AWAY then
        return idle.transition(self, ctx, input)
    end
    if input == INPUT_SHOOT or input == "lake_draw" or input == self.INPUT_INSPECT_BREAK_OUT
            or input == self.INPUT_INSPECT_RETREAT or ctx:getAimingProgress() > 0 then
        local track = ctx:getTrack(base.STATIC_TRACK_LINE, base.MAIN_TRACK)
        if not ctx:isStopped(track) then
            ctx:runAnimation("inspect_return", track, false, PLAY_ONCE_STOP, 0.16)
        end
        if input == INPUT_SHOOT then
            return idle.transition(self, ctx, input)
        end
        return self.main_track_states.idle
    end
    return idle.transition(self, ctx, input)
end

local blade = {}
function blade.transition(self, ctx, input)
    local track = ctx:getTrack(base.STATIC_TRACK_LINE, base.PARALLEL_TRACK_5)
    if input == "lake_end" or input == INPUT_PUT_AWAY or input == INPUT_DRAW then
        -- In third person a first-person crossfade may still be pending.
        -- stopAnimation alone stops its source, then TaCZ resumes the target
        -- on the next first-person frame. Replace both before releasing the
        -- track. static_idle is stopped here and never contributes a pose.
        if not ctx:isStopped(track) then
            ctx:runAnimation("static_idle", track, false, PLAY_ONCE_STOP, 0)
            ctx:stopAnimation(track)
        end
    elseif type(input) == "string" and string.sub(input, 1, 5) == "lake_" then
        -- Synchronized branch points share a pose on the source animation.
        -- Move into the next clip by the fraction of a render frame already
        -- elapsed. A crossfade here would freeze the outgoing wrist and then
        -- jump to the moving target when the fade ends.
        local linked, ns = string.match(input, "^(lake_attack_chain[2-5]):(%d+)$")
        if linked then
            ctx:runAnimation(linked, track, false, PLAY_ONCE_HOLD, 0)
            ctx:setAnimationProgress(track, tonumber(ns) / 1000000000, false)
            return blade
        end
        local repeatClip = input == "lake_idle" or input == "lake_run"
        ctx:runAnimation(input, track, false, repeatClip and LOOP or PLAY_ONCE_HOLD, 0.05)
    end
    return blade
end

function M:states()
    local states = base.states(self)
    states[#states + 1] = blade
    return states
end
return M
