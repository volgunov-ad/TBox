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
    can_decode_read_setpoint(true);
    expect_i("known 52F", can_decode_known(0x52F), 1);
    expect_i("known 470", can_decode_known(0x470), 1);
    expect_i("known unknown", can_decode_known(0x5EE), 0);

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
    expect_i("blow", st.blow_direction, 7);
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

    f[0] = 0xF7;
    f[6] = 0xB8;
    feed(&st, 0x52F, f);
    expect_i("auto on", st.fan_auto, 1);
    expect_i("fan cleared", st.fan_known, 0);
    expect_i("right 23", st.temp_right_c10, 230);
    expect_i("sync held", st.sync_on, 0);

    f[0] = 0x87;
    feed(&st, 0x52F, f);
    expect_i("fan gap", st.fan_known, 0);
    expect_i("auto gap", st.fan_auto, 0);

    memset(f, 0, sizeof(f));
    f[5] = 124;
    f[6] = 70;
    feed(&st, 0x535, f);
    expect_i("in", st.inside_c10, 220);
    expect_i("out", st.outside_c10, -50);

    memset(f, 0, sizeof(f));
    f[1] = 12;
    f[3] = 40;
    feed(&st, 0x53A, f);
    expect_i("aqi in", st.aqi_in, 12);
    expect_i("aqi out", st.aqi_out, 40);
    f[0] = 0xFF;
    f[1] = 0xFF;
    feed(&st, 0x53A, f);
    expect_i("aqi in cleared", st.aqi_in_known, 0);
    expect_i("aqi out held flag", st.aqi_out_known, 1);

    memset(f, 0, sizeof(f));
    f[0] = 0x05;
    f[1] = 0x00;
    f[2] = 125;
    f[4] = 50;
    f[5] = 0x01;
    f[6] = 0xE2;
    f[7] = 0x40;
    feed(&st, 0x430, f);
    expect_i("spd", st.speed_c10, 800);
    expect_i("volt", st.volt_c10, 125);
    expect_i("fuel", st.fuel_pct, 50);
    expect_i("odo", st.odo_km, 123456);

    memset(f, 0, sizeof(f));
    f[1] = 0x05;
    f[2] = 0x01;
    feed(&st, 0x502, f);
    expect_i("spd+", st.speed_acc_c10, 800);
    f[2] = 0x00;
    feed(&st, 0x502, f);
    expect_i("spd+ zero", st.speed_acc_c10, 0);

    memset(f, 0, sizeof(f));
    f[0] = 0x0C;
    f[1] = 0x80;
    feed(&st, 0x0FA, f);
    expect_i("rpm", st.rpm, 800);

    memset(f, 0, sizeof(f));
    f[2] = 184;
    feed(&st, 0x501, f);
    expect_i("cool", st.cool_c10, 900);

    memset(f, 0, sizeof(f));
    f[2] = 0x05;
    f[3] = 0x00;
    feed(&st, 0x4E0, f);
    expect_i("cons", st.cons_c10, 80);
    f[2] = 0xFF;
    f[3] = 0xFF;
    feed(&st, 0x4E0, f);
    expect_i("cons invalid", st.cons_known, 0);

    memset(f, 0, sizeof(f));
    f[0] = 0x3B;
    f[2] = 120;
    feed(&st, 0x300, f);
    expect_s("gear", st.gear_mode, "D");
    expect_i("gear n", st.gear_current, 3);
    expect_s("drv", st.gear_drive, "ECO");
    expect_i("oil", st.oil_c, 80);
    expect_s("work", st.gear_work, "0");

    memset(f, 0, sizeof(f));
    f[0] = 0x80;
    f[1] = 0x0F;
    f[2] = 0x0F;
    feed(&st, 0x0C4, f);
    expect_i("steer", st.steer_c10, 10);
    expect_i("steer spd", st.steer_spd, 15);

    memset(f, 0, sizeof(f));
    f[2] = 0x80;
    f[3] = 0x9F;
    feed(&st, 0x394, f);
    expect_i("echo", st.steer_echo_c10, 100);
    expect_i("steer kept", st.steer_c10, 10);

    memset(f, 0, sizeof(f));
    f[0] = 0x04;
    f[1] = 0x9B;
    f[2] = 0x04;
    f[3] = 0x9B;
    f[4] = 0x01;
    feed(&st, 0x313, f);
    expect_i("esp fl", st.esp_c10[0], 100);
    expect_i("pedal", st.pedal_pressed, 1);

    memset(f, 0, sizeof(f));
    f[2] = 0xC8;
    feed(&st, 0x391, f);
    expect_i("door", st.door_open, 1);

    memset(f, 0, sizeof(f));
    f[0] = 0x11;
    feed(&st, 0x393, f);
    expect_i("epb", st.epb_applied, 1);
    f[0] = 0x00;
    feed(&st, 0x393, f);
    expect_i("epb hold", st.epb_applied, 1);
    f[0] = 0x22;
    feed(&st, 0x393, f);
    expect_i("epb off", st.epb_applied, 0);

    memset(f, 0, sizeof(f));
    f[0] = 0x28;
    feed(&st, 0x4F0, f);
    expect_i("act", st.epb_act, 0x28);
    expect_i("epb untouched", st.epb_applied, 0);

    memset(f, 0, sizeof(f));
    f[3] = 0xFF;
    f[4] = 90;
    feed(&st, 0x51B, f);
    expect_i("tire t held off", st.tire_t_known, 0);
    expect_i("bar", st.tire_p_c100[0], 250);
    f[3] = 90;
    f[4] = 0xFF;
    feed(&st, 0x51B, f);
    expect_i("tire t", st.tire_c, 30);
    expect_i("bar held", st.tire_p_c100[0], 250);

    memset(f, 0, sizeof(f));
    f[1] = 1;
    f[2] = 0x21;
    feed(&st, 0x490, f);
    expect_i("atmo mode", st.atmo_mode, 1);
    expect_i("atmo bri", st.atmo_bri, 1);
    expect_i("atmo color", st.atmo_color, 2);

    memset(f, 0, sizeof(f));
    f[4] = 0x2B;
    feed(&st, 0x5C4, f);
    expect_i("seat l", st.seat_left, 3);
    expect_i("seat r", st.seat_right, 5);

    /* CEM_IPM 0x470 (MCU DWARF): right 22.5, left 22.0, fan 5, auto,
     * recirc inside, blow face+feet (1), rear, A/C display, sync. */
    can_decode_read_setpoint(false);
    memset(&st, 0, sizeof(st));
    st.temp_left_c10 = 111;
    st.temp_right_c10 = 111;
    memset(f, 0, sizeof(f));
    f[0] = (uint8_t)((45u << 2) | (44u & 3u));
    f[1] = (uint8_t)(((44u >> 2) << 4) | 5u);
    f[2] = (uint8_t)((1u << 6) | (1u << 2));
    f[3] = (uint8_t)(1u << 6);
    f[5] = (uint8_t)((1u << 5) | (1u << 4) | (1u << 3));
    f[7] = (uint8_t)((5u << 3) | 3u);
    feed(&st, 0x470, f);
    expect_i("st left", st.temp_left_c10, 220);
    expect_i("st right", st.temp_right_c10, 225);
    expect_i("st fan", st.fan_speed, 5);
    expect_i("st fan known", st.fan_known, 1);
    expect_i("st auto", st.fan_auto, 1);
    expect_i("st ac", st.ac_on, 1);
    expect_i("st sync", st.sync_on, 1);
    expect_i("st recirc", st.recirc_on, 1);
    expect_i("st rear", st.rear_defrost, 1);
    expect_i("st mode", st.mode, CLIMATE_MODE_FACE_FEET);
    expect_i("st blow number hidden", st.blow_known, 0);
    expect_i("st seat l", st.seat_left, 3);
    expect_i("st seat r", st.seat_right, 5);

    f[0] = 0x47;
    f[1] = 0xA1;
    f[5] = 0x58;
    f[6] = 0x02;
    feed(&st, 0x52F, f);
    expect_i("setpoint ignored left", st.temp_left_c10, 220);
    expect_i("setpoint ignored sync", st.sync_on, 1);
    expect_i("setpoint ignored fan", st.fan_speed, 5);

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

        can_decode_read_setpoint(true);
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

    if (g_fail != 0) {
        printf("%d FAILED\n", g_fail);
        return 1;
    }
    printf("DECODE OK\n");
    return 0;
}
