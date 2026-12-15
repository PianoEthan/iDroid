// SPDX-License-Identifier: GPL-3.0-or-later
#import <Foundation/Foundation.h>
#import <objc/runtime.h>
#include <dlfcn.h>

// The snapshot service returns an opaque black IOSurface with a success status.
// Let MapKit render in the widget instead, keeping its camera, annotations,
// attribution, scale and traits. Copying the returned CGImage is already too late.
static BOOL useSnapshotService(id options, SEL cmd) { return NO; }

__attribute__((constructor)) static void installMapWidget(void) {
  const char *name = getprogname();
  if (!name || strcmp(name, "GeneralMapsWidget")) return;
  dlopen("/System/Library/Frameworks/MapKit.framework/MapKit", RTLD_LAZY | RTLD_LOCAL);
  Method method = class_getInstanceMethod(objc_lookUpClass("MKMapSnapshotOptions"),
                                          sel_registerName("_useSnapshotService"));
  if (method && !strcmp(method_getTypeEncoding(method), "B16@0:8"))
    method_setImplementation(method, (IMP)useSnapshotService);
}
