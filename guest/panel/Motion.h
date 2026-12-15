// SPDX-License-Identifier: GPL-3.0-or-later
#pragma once
#include <stdbool.h>
#include <stdint.h>
#include <sys/sysctl.h>
#include <math.h>

// MotionLink.java, little endian. Android sensor timestamps are ns since boot.
enum { Accelerometer, Gyro, Magnetometer, Gravity, Linear, Rotation };
typedef struct { float x, y, z; } Vector3;
typedef struct {
  uint32_t valid;
  int32_t accuracy;
  uint64_t time[6];
  Vector3 acceleration, rate, field, gravity, linear;
  float x, y, z, w, heading, headingError;
} MotionSample;
_Static_assert(sizeof(MotionSample) == 144, "MotionLink sample");
static inline bool hasSensor(const MotionSample *s, int type) { return (s->valid & (1u << type)) != 0; }
static inline bool readMotion(MotionSample *s) {
  size_t size = sizeof *s;
  return !sysctlbyname("net.idroid.motion", s, &size, NULL, 0) && size == sizeof *s && s->valid;
}
