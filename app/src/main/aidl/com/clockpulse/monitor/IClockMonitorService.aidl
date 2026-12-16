package com.clockpulse.monitor;

interface IClockMonitorService {
    void destroy();
    String readTelemetryJson();
    String detectGpuPaths();
}
