#include <stdio.h>
#include <string.h>

#include "can_decode.h"

static int g_fail;

static void expect_i(const char *name, long long got, long long want)
{
    if (got != want) {
        printf("FAIL %s got %lld want %lld\n", name, got, want);
        g_fail++;
    }
}

static void expect_s(const char *name, const char *got, const char *want)
{
    if (strcmp(got, want) != 0) {
        printf("FAIL %s got %s want %s\n", name, got, want);
        g_fail++;
    }
}

static void feed(climate_state_t *st, unsigned id, const unsigned char *data)
{
    can_decode_apply(st, id, data, 8);
}

int main(void)
{
    climate_state_t st;
    unsigned char f[8];

    memset(&st, 0, sizeof(st));
    st.temp_right_c10 = 111;
    expect_i("known 52F", can_decode_known(0x52F), 1);
    expect_i("known 51A", can_decode_known(0x51A), 1);
    expect_i("drop 470", can_decode_known(0x470), 0);
    expect_i("known unknown", can_decode_known(0x5EE), 0);

    /* ModeAdjust=7 idle, fan=4, AC/recirc/rear present — sticky mode. */
    memset(f, 0, sizeof(f));
    f[0] = 0x47;
    f[1] = 0xA1;
    f[5] = 0x58;
    f[6] = 0xB0;
    feed(&st, 0x52F, f);
    expect_i("left", st.temp_left_c10, 220);
    expect_i("right", st.temp_right_c10, 220);
    expect_i("fan", st.fan_speed, 4);
    expect_i("fan known", st.fan_known, 1);
    expect_i("auto", st.fan_auto, 0);
    expect_i("mode idle held", st.mode, 0);
    expect_i("blow idle held", st.blow_known, 0);
    expect_i("ac", st.ac_on, 1);
    expect_i("recirc", st.recirc_on, 1);
    expect_i("rear", st.rear_defrost, 1);
    expect_i("sync still", st.sync_on, 0);

    f[5] = 0x00;
    f[6] = 0xB4;
    feed(&st, 0x52F, f);
    expect_i("left held", st.temp_left_c10, 220);
    expect_i("right 22.5", st.temp_right_c10, 225);

    f[6] = 0x02;
    feed(&st, 0x52F, f);
    expect_i("sync on", st.sync_on, 1);
    expect_i("right held", st.temp_right_c10, 225);
    f[6] = 0x01;
    feed(&st, 0x52F, f);
    expect_i("sync off", st.sync_on, 0);
    expect_i("right still", st.temp_right_c10, 225);

    /* BlowSpeed idle 0xF does not clear fan; AutoState=2 turns auto on. */
    f[0] = 0xF7;
    f[4] = (unsigned char)(2u << 3);
    f[6] = 0xB8;
    feed(&st, 0x52F, f);
    expect_i("auto on", st.fan_auto, 1);
    expect_i("fan held under auto", st.fan_known, 1);
    expect_i("fan level held", st.fan_speed, 4);
    expect_i("right 23", st.temp_right_c10, 230);
    expect_i("sync held", st.sync_on, 0);

    /* Fan gap 8 + mode idle: leave fan/auto alone. */
    f[0] = 0x87;
    f[4] = 0;
    feed(&st, 0x52F, f);
    expect_i("fan gap held", st.fan_known, 1);
    expect_i("auto gap held", st.fan_auto, 1);

    /* Sparse AC-off pulse keeps unrelated sticky fields. */
    {
        climate_state_t sticky;
        memset(&sticky, 0, sizeof(sticky));
        sticky.temp_left_c10 = 220;
        sticky.temp_left_known = true;
        sticky.fan_speed = 5;
        sticky.fan_known = true;
        sticky.ac_on = true;
        sticky.recirc_on = true;
        sticky.mode = CLIMATE_MODE_FEET;
        memset(f, 0, sizeof(f));
        f[0] = 0xF7;
        f[1] = 0x10;
        feed(&sticky, 0x52F, f);
        expect_i("delta ac off", sticky.ac_on, 0);
        expect_i("delta fan held", sticky.fan_speed, 5);
        expect_i("delta left held", sticky.temp_left_c10, 220);
        expect_i("delta recirc held", sticky.recirc_on, 1);
        expect_i("delta mode held", sticky.mode, CLIMATE_MODE_FEET);
    }

    /* Vehicle page: TBox CanFramesProcess IDs / formulas. */
    expect_i("known 0x430", can_decode_known(0x430), 1);
    expect_i("known 0x535", can_decode_known(0x535), 1);
    expect_i("known 0xFA", can_decode_known(0xFA), 1);
    expect_i("drop MCU 0x301", can_decode_known(0x301), 0);
    expect_i("drop MCU 0x4B2", can_decode_known(0x4B2), 0);

    memset(f, 0, sizeof(f));
    /* speed raw 1280 → 80.0 km/h; volt 136 → 13.6 V; fuel 50; odo nibble-BE 0x1E240 → 123456 */
    f[0] = 0x05;
    f[1] = 0x00; /* 0x0500 / 16 = 80 */
    f[2] = 136;
    f[4] = 50;
    f[5] = 0x01;
    f[6] = 0xE2;
    f[7] = 0x40;
    feed(&st, 0x430, f);
    expect_i("spd", st.speed_c10, 800);
    expect_i("volt", st.volt_c10, 136);
    expect_i("fuel", st.fuel_pct, 50);
    expect_i("odo", st.odo_km, 123456);

    memset(f, 0, sizeof(f));
    /* accurate: b2==0 forces 0; use raw 0x501 → (1281*5)/8 = 800 c10. */
    f[1] = 0x05;
    f[2] = 0x01;
    feed(&st, 0x502, f);
    expect_i("spd acc", st.speed_acc_c10, 800);

    memset(f, 0, sizeof(f));
    /* RPM raw 3200 → 800; gas 128 → ~50.1%; torque raw 2100 → 50 Nm */
    f[0] = 0x0C;
    f[1] = 0x80;
    f[3] = 128;
    f[4] = 0x08;
    f[5] = 0x34; /* 2100 */
    feed(&st, 0xFA, f);
    expect_i("rpm", st.rpm, 800);
    expect_i("gas", st.gas_pct_c10, 501); /* 128*1000/255 */
    expect_i("torque", st.torque_nm, 50);

    memset(f, 0, sizeof(f));
    f[5] = 128; /* throttle */
    feed(&st, 0x278, f);
    expect_i("throttle", st.throttle_pct_c10, 501);

    memset(f, 0, sizeof(f));
    f[2] = 120; /* cool: 120*0.75-48 = 42 → c10 420; (120*15)/2-480 = 420 */
    feed(&st, 0x501, f);
    expect_i("cool", st.cool_c10, 420);

    memset(f, 0, sizeof(f));
    /* steer raw 32767+160 = 32927 → 10.0°; spd 15 */
    f[0] = 0x80;
    f[1] = 0x9F; /* 32927 */
    f[2] = 15;
    feed(&st, 0xC4, f);
    expect_i("steer", st.steer_c10, 100);
    expect_i("steer spd", st.steer_spd, 15);

    memset(f, 0, sizeof(f));
    f[0] = 0x00;
    f[1] = 0x0C; /* AQI in 12 */
    f[2] = 0x00;
    f[3] = 0x28; /* AQI out 40 */
    feed(&st, 0x53A, f);
    expect_i("aqi in", st.aqi_in, 12);
    expect_i("aqi out", st.aqi_out, 40);
    f[0] = 0xFF;
    f[1] = 0xFF;
    feed(&st, 0x53A, f);
    expect_i("aqi in cleared", st.aqi_in_known, 0);
    expect_i("aqi out held", st.aqi_out_known, 1);

    memset(f, 0, sizeof(f));
    f[2] = 0x01;
    f[3] = 0xA4; /* range 420 */
    feed(&st, 0x530, f);
    expect_i("range", st.range_km, 420);

    memset(f, 0, sizeof(f));
    f[2] = 0x05;
    f[3] = 0x00; /* cons raw 1280 / 160 = 8.0 → c10 80 */
    feed(&st, 0x4E0, f);
    expect_i("cons", st.cons_c10, 80);

    memset(f, 0, sizeof(f));
    /* inside/out: raw 120 → 120*0.5-40 = 20 → c10 200 */
    f[5] = 120;
    f[6] = 120;
    feed(&st, 0x535, f);
    expect_i("inside", st.inside_c10, 200);
    expect_i("outside", st.outside_c10, 200);

    memset(f, 0, sizeof(f));
    f[3] = 90; /* tire t 30°C */
    f[4] = 72; /* 72/36 = 2.00 bar → c100 200 */
    f[5] = 72;
    f[6] = 72;
    f[7] = 72;
    feed(&st, 0x51B, f);
    expect_i("tire t", st.tire_c, 30);
    expect_i("tire lf", st.tire_p_c100[0], 200);

    memset(f, 0, sizeof(f));
    f[1] = 0x01; /* mode on */
    f[2] = 0x21; /* colour=2, bri=1 */
    feed(&st, 0x490, f);
    expect_i("atmo mode", st.atmo_mode, 1);
    expect_i("atmo bri", st.atmo_bri, 1);
    expect_i("atmo color", st.atmo_color, 2);

    memset(f, 0, sizeof(f));
    f[2] = 0xC8;
    feed(&st, 0x391, f);
    expect_i("door", st.door_open, 1);
    f[4] = 0x01; /* brake on 0x313 */
    feed(&st, 0x313, f);
    expect_i("pedal", st.pedal_pressed, 1);

    memset(f, 0, sizeof(f));
    f[0] = 0x1B; /* D1 */
    f[1] = 0x01; /* NOR, no change */
    f[2] = 90;   /* oil 50°C */
    f[3] = 0x20; /* prep 2 */
    f[5] = 0xA1; /* work 1 */
    feed(&st, 0x300, f);
    expect_s("gear", st.gear_mode, "D");
    expect_i("gear n", st.gear_current, 1);
    expect_s("drive", st.gear_drive, "NOR");
    expect_i("prep", st.gear_prep, 2);
    expect_i("oil", st.oil_c, 50);

    memset(f, 0, sizeof(f));
    f[0] = 90; /* cruise */
    feed(&st, 0x305, f);
    expect_i("cruise", st.cruise_kmh, 90);

    memset(f, 0, sizeof(f));
    f[0] = 0x28; /* EPB apply in progress */
    feed(&st, 0x4F0, f);
    expect_i("epb act", st.epb_act, 0x28);
    f[0] = 0x11; /* EPB applied level */
    feed(&st, 0x393, f);
    expect_i("epb on", st.epb_applied, 1);

    /* 0x470 is not climate on the car bus — ignored. */
    memset(&st, 0, sizeof(st));
    st.temp_left_c10 = 111;
    st.temp_right_c10 = 111;
    memset(f, 0, sizeof(f));
    f[0] = 0x24;
    f[2] = 0x07;
    f[3] = 0xCD;
    f[7] = 0xC7;
    feed(&st, 0x470, f);
    expect_i("470 ignored left", st.temp_left_c10, 111);
    expect_i("470 ignored fan known", st.fan_known, 0);

    /* 0x51A after TEMP_R (can_000018): b5=04 → no auto/sync/AC; right not mirrored. */
    memset(f, 0, sizeof(f));
    f[0] = 0xBA;
    f[1] = 0xE6;
    f[2] = 0x88;
    f[3] = 0xB0;
    f[4] = 0x04;
    f[5] = 0x04;
    f[6] = 0xA0;
    f[7] = 0x39;
    feed(&st, 0x51A, f);
    expect_i("51a left", st.temp_left_c10, 230);
    expect_i("51a left known", st.temp_left_known, 1);
    expect_i("51a right fr", st.temp_right_c10, 230);
    expect_i("51a fan", st.fan_speed, 6);
    expect_i("51a mode feet", st.mode, CLIMATE_MODE_FEET);
    expect_i("51a recirc off", st.recirc_on, 0);
    expect_i("51a rear off", st.rear_defrost, 0);
    expect_i("51a auto off", st.fan_auto, 0);
    expect_i("51a sync off", st.sync_on, 0);
    expect_i("51a ac off", st.ac_on, 0);
    expect_i("51a climate on", st.climate_on, 1);

    /* AUTO + SYNC + AC bits in b5; rear on F0; setpoint 23.5. */
    f[0] = 0xBE;
    f[1] = 0xF6;
    f[3] = 0xF0;
    f[5] = 0x38; /* auto|sync|AC */
    feed(&st, 0x51A, f);
    expect_i("51a 23.5", st.temp_left_c10, 235);
    expect_i("51a sync mirrors right", st.temp_right_c10, 235);
    expect_i("51a auto", st.fan_auto, 1);
    expect_i("51a sync", st.sync_on, 1);
    expect_i("51a ac", st.ac_on, 1);
    expect_i("51a rear on", st.rear_defrost, 1);
    expect_i("51a fan held under auto", st.fan_speed, 6);

    /* Recirc in (can_000020): b2 48. */
    f[2] = 0x48;
    f[3] = 0xB0;
    f[5] = 0x1C; /* auto|sync */
    feed(&st, 0x51A, f);
    expect_i("51a recirc on", st.recirc_on, 1);
    expect_i("51a rear off again", st.rear_defrost, 0);
    expect_i("51a ac sticky off", st.ac_on, 0);

    /* Seats from TBM 0x5C4 (b4 bits 0..2 left, 3..5 right). */
    memset(f, 0, sizeof(f));
    f[4] = (uint8_t)((5u << 3) | 3u);
    feed(&st, 0x5C4, f);
    expect_i("seat l", st.seat_left, 3);
    expect_i("seat r", st.seat_right, 5);

    /* IHU_5 pack round-trip (MCU IlPutTx bitfields). */
    {
        climate_state_t want;
        memset(&want, 0, sizeof(want));
        want.temp_left_c10 = 220;
        want.temp_left_known = true;
        want.temp_right_c10 = 225;
        want.temp_right_known = true;
        want.fan_speed = 4;
        want.fan_known = true;
        want.fan_auto = true;
        want.ac_on = true;
        want.sync_on = true;
        want.recirc_on = false;
        want.rear_defrost = true;
        want.mode = CLIMATE_MODE_FEET;
        memset(f, 0xA5, sizeof(f));
        can_decode_pack_ihu5(f, &want);
        expect_i("pack mode", f[0] & 0x07, 2);
        expect_i("pack fan", (f[0] >> 4) & 0x0F, 4);
        expect_i("pack recirc", f[1] & 0x03, 2);
        expect_i("pack ac", (f[1] >> 4) & 0x03, 2);
        expect_i("pack rear", (f[1] >> 6) & 0x03, 2);
        expect_i("pack auto", (f[4] >> 3) & 0x03, 2);
        expect_i("pack left", (f[5] >> 1) & 0x7F, 44);
        expect_i("pack right hi", f[5] & 0x01, 0);
        expect_i("pack right lo", (f[6] >> 2) & 0x3F, 45);
        expect_i("pack sync", f[6] & 0x03, 2);
        expect_i("pack preserve b2", f[2], 0xA5);
        expect_i("pack preserve b3", f[3], 0xA5);

        memset(&st, 0, sizeof(st));
        feed(&st, 0x52F, f);
        expect_i("rt left", st.temp_left_c10, 220);
        expect_i("rt right", st.temp_right_c10, 225);
        expect_i("rt fan", st.fan_speed, 4);
        expect_i("rt auto", st.fan_auto, 1);
        expect_i("rt ac", st.ac_on, 1);
        expect_i("rt sync", st.sync_on, 1);
        expect_i("rt recirc", st.recirc_on, 0);
        expect_i("rt rear", st.rear_defrost, 1);
        expect_i("rt mode", st.mode, CLIMATE_MODE_FEET);
    }

    /* HU-style sparse pulses from bench logs (can_000001 / can_000007, 2026-12-09). */
    {
        climate_state_t want;
        memset(&want, 0, sizeof(want));
        memset(f, 0xFF, sizeof(f));

        want.ac_on = false;
        can_decode_pack_ihu5_delta(f, IHU5_DELTA_AC, &want);
        expect_i("delta ac off b0", f[0], 0xF7);
        expect_i("delta ac off b1", f[1], 0x10);
        expect_i("delta ac off rest", f[2] | f[3] | f[4] | f[5] | f[6] | f[7], 0);

        want.ac_on = true;
        can_decode_pack_ihu5_delta(f, IHU5_DELTA_AC, &want);
        expect_i("delta ac on", f[1], 0x20);

        want.fan_speed = 3;
        want.fan_known = true;
        can_decode_pack_ihu5_delta(f, IHU5_DELTA_FAN, &want);
        expect_i("delta fan3", f[0], 0x37);
        expect_i("delta fan3 clear", f[1] | f[5] | f[6], 0);

        want.mode = CLIMATE_MODE_FEET_DEFROST;
        can_decode_pack_ihu5_delta(f, IHU5_DELTA_MODE, &want);
        expect_i("delta feet/defrost", f[0], 0xF3);

        want.mode = CLIMATE_MODE_FACE;
        can_decode_pack_ihu5_delta(f, IHU5_DELTA_MODE, &want);
        expect_i("delta face", f[0], 0xF0);

        want.recirc_on = false;
        can_decode_pack_ihu5_delta(f, IHU5_DELTA_RECIRC, &want);
        expect_i("delta recirc off", f[0], 0xF7);
        expect_i("delta recirc off b1", f[1], 0x02);

        want.sync_on = true;
        can_decode_pack_ihu5_delta(f, IHU5_DELTA_SYNC, &want);
        expect_i("delta sync on b0", f[0], 0xF7);
        expect_i("delta sync on b6", f[6], 0x02);

        want.temp_left_c10 = 220;
        want.temp_left_known = true;
        can_decode_pack_ihu5_delta(f, IHU5_DELTA_TEMP_LEFT, &want);
        expect_i("delta temp22 b0", f[0], 0xF7);
        expect_i("delta temp22 b5", f[5], 0x58);
        expect_i("delta temp22 b6", f[6], 0);

        want.climate_on = true;
        can_decode_pack_ihu5_delta(f, IHU5_DELTA_FRONT_OFF, &want);
        expect_i("delta front on", f[1], 0x08);

        want.climate_on = false;
        can_decode_pack_ihu5_delta(f, IHU5_DELTA_FRONT_OFF, &want);
        expect_i("delta front off", f[1], 0x04);

        want.temp_left_c10 = 160;
        want.temp_left_known = true;
        can_decode_pack_ihu5_delta(f, IHU5_DELTA_TEMP_KNOB, &want);
        expect_i("delta knob 16C", f[2], 1);
        want.temp_left_c10 = 300;
        can_decode_pack_ihu5_delta(f, IHU5_DELTA_TEMP_KNOB, &want);
        expect_i("delta knob 30C", f[2], 29);

        can_decode_pack_ihu15_seat(f, true, 1);
        expect_i("ihu15 fl1 b0", f[0], 0x04);
        expect_i("ihu15 fl1 b1", f[1], 0xE0);
        expect_i("ihu15 fl1 b6", f[6], 0x38);

        want.ws_heat_on = true;
        can_decode_pack_rbcm_delta(f, RBCM_DELTA_WS_HEAT, &want);
        expect_i("rbcm ws on", f[2], 0x02);
        want.seat_rear_left = 3;
        want.seat_rear_known = true;
        can_decode_pack_rbcm_delta(f, RBCM_DELTA_SEAT_REAR_L, &want);
        expect_i("rbcm rl3", f[0], 0x03);
    }

    /* Single-zone panel: FL moves, FR stuck — can_000002 style. */
    {
        climate_state_t one;
        memset(&one, 0, sizeof(one));
        memset(f, 0, sizeof(f));
        f[0] = 0xD2;
        f[1] = 0x01; /* FL=32 → 16.0; fan=1; FrontOFFSts=0 → climate on */
        f[2] = 0x8C;
        f[3] = 0xB0;
        f[5] = 0x00;
        feed(&one, 0x51A, f);
        expect_i("fl 16 left", one.temp_left_c10, 160);
        expect_i("fr 26 right", one.temp_right_c10, 260);
        expect_i("fl climate on", one.climate_on, 1);

        f[2] = 0x8E; /* FrontOFFSts bit1 */
        feed(&one, 0x51A, f);
        expect_i("fl climate off", one.climate_on, 0);
    }

    /* 0x4E0 RBCM: rear seats + windscreen FB. */
    {
        climate_state_t rb;
        memset(&rb, 0, sizeof(rb));
        memset(f, 0, sizeof(f));
        f[0] = (uint8_t)((2u << 3) | 4u); /* RL=4 RR=2 */
        f[1] = 0x01; /* FGHeat on */
        f[2] = 0x05;
        f[3] = 0x00;
        feed(&rb, 0x4E0, f);
        expect_i("rear l", rb.seat_rear_left, 4);
        expect_i("rear r", rb.seat_rear_right, 2);
        expect_i("ws heat", rb.ws_heat_on, 1);
        expect_i("cons still", rb.cons_c10, 80);
    }

    /* IHU_7 (0x453) wall clock — vehicle canlog 2026-12: 14 2B 01 10 00 13 86 80. */
    expect_i("known IHU_7", can_decode_known(0x453), 1);
    memset(&st, 0, sizeof(st));
    memset(f, 0, sizeof(f));
    f[0] = 0x14;
    f[1] = 0x2B;
    f[2] = 0x01;
    f[3] = 0x10;
    f[5] = 0x13;
    f[6] = 0x86;
    f[7] = 0x80;
    {
        can_ihu7_clock_t clk;
        expect_i("ihu7 parse", can_decode_ihu7_clock(f, 8, &clk), 1);
        expect_i("parse hour", clk.hour, 20);
        expect_i("parse month", clk.month, 12);
        expect_i("parse year", clk.year, 2026);
    }
    expect_i("ihu7 apply", can_decode_apply(&st, 0x453, f, 8), 1);
    expect_i("clock known", st.clock_known, 1);
    expect_i("clock hour", st.clock_hour, 20);
    expect_i("clock min", st.clock_minute, 43);
    expect_i("clock sec", st.clock_second, 17);
    expect_i("clock day", st.clock_day, 9);
    expect_i("clock month", st.clock_month, 12);
    expect_i("clock year", st.clock_year, 2026);

    f[3] = 0x20; /* second 18 */
    expect_i("ihu7 sec18", can_decode_apply(&st, 0x453, f, 8), 1);
    expect_i("clock sec18", st.clock_second, 18);

    /* Month glue was wrong as Month_0 alone (→9); Month_1 is the high bit. */
    memset(f, 0, sizeof(f));
    f[0] = 0;
    f[1] = 0;
    f[5] = (1u << 1); /* day=1, month1=0 */
    f[6] = (4u << 5); /* month0=4 → month=4 */
    f[7] = (2u << 6); /* year0=2, year1=0 → 2002 */
    expect_i("ihu7 apr", can_decode_apply(&st, 0x453, f, 8), 1);
    expect_i("clock apr", st.clock_month, 4);
    expect_i("clock y2002", st.clock_year, 2002);

    memset(f, 0xFF, sizeof(f)); /* invalid ranges */
    expect_i("ihu7 bad", can_decode_apply(&st, 0x453, f, 8), 0);
    expect_i("clock kept", st.clock_known, 1);
    expect_i("clock kept month", st.clock_month, 4);

    if (g_fail != 0) {
        printf("%d FAILED\n", g_fail);
        return 1;
    }
    printf("DECODE OK\n");
    return 0;
}
