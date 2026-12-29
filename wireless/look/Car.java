/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.wlcp.look;

import org.dsi.ifc.carcomfort.DoorLockingLockStatus;
import org.dsi.ifc.carvehiclestates.DynamicVehicleInfoHighFrequent;
import org.dsi.ifc.carvehiclestates.DynamicVehicleInfoMidFrequent;
import org.dsi.ifc.global.CarBCCurrentRange;
import org.dsi.ifc.global.CarBCDistance;
import org.dsi.ifc.global.CarBCSpeed;
import org.dsi.ifc.global.CarBCTemperature;

/** What the car says, for the home screen's car strip and the performance panel (docs/look.md): the latest value of each,
 *  and the highest since the unit started. Filled by CarFeed from the car's own updates, on the car's thread; read on the
 *  HMI thread, so everything is under one lock.
 *
 *  Units as the factory's sport screen (ASLTargetSportHmi) takes them: boost is the absolute charge-air pressure in bar,
 *  lateral acceleration in g, longitudinal in m/s2 (it divides that one by 9.81). Power and torque as the car sends them
 *  (kW, Nm). A value the car hasn't sent, or sent as not valid, is unknown and shown as "-". Java 1.2 only. */
public final class Car {
    static final int VALID = 1;
    /** transmission modes and units, as org.dsi.ifc.global.CarConstants */
    static final int MODE_P = 1, MODE_R = 2, MODE_N = 3, MODE_D = 4, MODE_S = 5, MPH = 1, MILES = 1, FAHRENHEIT = 1;
    static final float G = 9.81f;

    // the latest values; NaN or -1 where unknown
    float speed = Float.NaN, boost = Float.NaN, power = Float.NaN, latG = Float.NaN, longG = Float.NaN, brake = Float.NaN;
    float battery = Float.NaN, oil = Float.NaN, coolant = Float.NaN, outside = Float.NaN;
    int rpm = -1, torque = Integer.MIN_VALUE, throttle = -1, gear = -1, mode = 0, range = -1;
    boolean mph, miles, fahrenheit;
    String open = "";
    /** the highest since the start */
    float maxBoost = Float.NaN, maxPower = Float.NaN, maxG = Float.NaN;
    int maxTorque = Integer.MIN_VALUE;
    /** when the last update came (ms), 0: none yet */
    long seen;

    /** One update from the car: the listener method's name and its arguments. Unknown ones are left alone. */
    public synchronized void update(String method, Object[] a, long now) {
        if (a == null || a.length == 0 || a[0] == null) {
            return;
        }
        Object o = a[0];
        if (o instanceof DynamicVehicleInfoHighFrequent && "updateDynamicVehicleInfoHighFrequent".equals(method)) {
            high((DynamicVehicleInfoHighFrequent) o);
        } else if (o instanceof DynamicVehicleInfoMidFrequent && "updateDynamicVehicleInfoMidFrequent".equals(method)) {
            DynamicVehicleInfoMidFrequent m = (DynamicVehicleInfoMidFrequent) o;
            gear = m.currentGear;
            mode = m.automaticGearShiftTransMode;
            battery = m.batteryVoltage > 0f ? m.batteryVoltage : Float.NaN;
        } else if (o instanceof CarBCDistance && "updateBCTotalCurrentRange".equals(method)) {
            CarBCDistance d = (CarBCDistance) o;
            range = d.distanceValueState == VALID ? (int) Math.round(d.distanceValue) : -1;
            miles = d.distanceUnit == MILES;
        } else if (o instanceof CarBCCurrentRange && "updateBCCurrentRange1".equals(method) && range < 0) {
            CarBCCurrentRange r = (CarBCCurrentRange) o;
            range = r.state == VALID ? r.currentRangeValue : -1;
            miles = r.currentRangeUnit == MILES;
        } else if (o instanceof CarBCTemperature) {
            CarBCTemperature t = (CarBCTemperature) o;
            float v = t.state == VALID ? t.temperatureValue : Float.NaN;
            fahrenheit = t.temperatureUnit == FAHRENHEIT;
            if ("updateBCOutsideTemperature".equals(method)) {
                outside = v;
            } else if ("updateBCOilTemperatureValue".equals(method)) {
                oil = v;
            } else if ("updateBCCoolantTemperature".equals(method)) {
                coolant = v;
            } else {
                return;
            }
        } else if (o instanceof DoorLockingLockStatus && "updateDoorLockingLockStatus".equals(method)) {
            open = doors((DoorLockingLockStatus) o);
        } else {
            return;
        }
        seen = now;
    }

    private void high(DynamicVehicleInfoHighFrequent h) {
        CarBCSpeed s = h.vehicleSpeed;
        speed = s != null && s.speedValueState == VALID ? s.speedValue : Float.NaN;
        mph = s != null && s.speedUnit == MPH;
        rpm = h.engineSpeed >= 0 && h.engineSpeed < 20000 ? h.engineSpeed : -1;
        boost = h.absChargingAirPressure > 0f && h.absChargingAirPressure < 6f ? h.absChargingAirPressure : Float.NaN;
        power = h.currentOutputPower;
        torque = h.currentTorque;
        latG = h.lateralAcceleration;
        longG = h.longitudinalAcceleration / G;
        throttle = h.acceleratorPosition >= 0 && h.acceleratorPosition <= 100 ? h.acceleratorPosition : -1;
        brake = h.brakePressure;
        maxBoost = higher(maxBoost, boost);
        maxPower = higher(maxPower, power);
        if (torque > maxTorque) {
            maxTorque = torque;
        }
        maxG = higher(maxG, totalG());
    }

    static float higher(float max, float v) {
        return v != v ? max : max != max || v > max ? v : max;
    }

    float totalG() {
        return latG != latG || longG != longG ? Float.NaN : (float) Math.sqrt(latG * latG + longG * longG);
    }

    /** "Boot open", "Driver's door and bonnet open", or "" */
    static String doors(DoorLockingLockStatus d) {
        String[] names = {"Driver's door", "Passenger door", "Rear left door", "Rear right door", "Bonnet", "Boot"};
        int[] state = {d.driverDoor, d.codriverDoor, d.fondDoorLeft, d.fondDoorRight, d.hood, d.bootlid};
        int n = 0;
        StringBuffer s = new StringBuffer();
        String last = null;
        for (int i = 0; i < state.length; i++) {
            if (state[i] != 1) {
                continue;
            }
            if (last != null) {
                s.append(n > 1 ? ", " : "").append(last);
            }
            last = n == 0 ? names[i] : names[i].toLowerCase();
            n++;
        }
        if (n == 0) {
            return "";
        }
        if (n > 1) {
            s.append(" and ");
        }
        return s.append(last).append(" open").toString();
    }

    /** everything unknown again (the desk checks) */
    public synchronized void clear() {
        Car c = new Car();
        speed = c.speed; boost = c.boost; power = c.power; latG = c.latG; longG = c.longG; brake = c.brake; battery = c.battery;
        oil = c.oil; coolant = c.coolant; outside = c.outside; rpm = c.rpm; torque = c.torque; throttle = c.throttle; gear = c.gear;
        mode = c.mode; range = c.range; open = c.open; maxBoost = c.maxBoost; maxPower = c.maxPower; maxG = c.maxG;
        maxTorque = c.maxTorque; seen = 0;
    }

    /** a copy, so the screen reads one moment */
    public synchronized Car copy() {
        Car c = new Car();
        c.speed = speed; c.boost = boost; c.power = power; c.latG = latG; c.longG = longG; c.brake = brake;
        c.battery = battery; c.oil = oil; c.coolant = coolant; c.outside = outside; c.rpm = rpm; c.torque = torque;
        c.throttle = throttle; c.gear = gear; c.mode = mode; c.range = range; c.mph = mph; c.miles = miles;
        c.fahrenheit = fahrenheit; c.open = open; c.maxBoost = maxBoost; c.maxPower = maxPower; c.maxG = maxG;
        c.maxTorque = maxTorque; c.seen = seen;
        return c;
    }

    // ---- as text

    static final String NONE = "-";

    /** the speed alone, "52"; NONE while unknown */
    public String speedNumber() {
        return speed != speed ? NONE : String.valueOf(Math.round(speed));
    }

    public String speedUnit() {
        return mph ? "mph" : "km/h";
    }

    public String speedText() {
        return speed != speed ? NONE : String.valueOf(Math.round(speed)).concat(mph ? " mph" : " km/h");
    }

    /** P, R, N, D3, S4, or the gear alone */
    public String gearText() {
        String m = mode == MODE_P ? "P" : mode == MODE_R ? "R" : mode == MODE_N ? "N" : mode == MODE_D ? "D" : mode == MODE_S ? "S" : "";
        if (mode == MODE_P || mode == MODE_R || mode == MODE_N) {
            return m;
        }
        if (gear > 0 && gear <= 10) {
            return m.concat(String.valueOf(gear));
        }
        return gear == 0 ? "N" : m.length() > 0 ? m : NONE;
    }

    public String rangeText() {
        return range < 0 ? NONE : String.valueOf(range).concat(miles ? " mi" : " km");
    }

    public String temperatureText(float t) {
        return t != t ? NONE : String.valueOf(Math.round(t)).concat(fahrenheit ? "\u00b0F" : "\u00b0C");
    }

    public static String number(float v, int decimals) {
        if (v != v) {
            return NONE;
        }
        if (decimals <= 0) {
            return String.valueOf(Math.round(v));
        }
        int scale = decimals == 1 ? 10 : 100;
        long n = Math.round(Math.abs(v) * scale);
        String frac = String.valueOf(n % scale);
        while (frac.length() < decimals) {
            frac = "0".concat(frac);
        }
        return (v < 0 && n != 0 ? "-" : "").concat(String.valueOf(n / scale)).concat(".").concat(frac);
    }

    /** whether anything came from the car at all */
    public boolean any() {
        return seen != 0;
    }
}
