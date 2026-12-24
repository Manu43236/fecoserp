package com.fecos.tanks;

/** How leftover chemical is accounted for when a tank is removed from a well with level > 0. */
public enum TankDispositionType {
    RETURN_TO_WAREHOUSE, // stock receipt at a warehouse (target = warehouseId)
    TRANSFER_TO_TANK,    // refill another tank (target = tankId)
    CLIENT_HANDOVER,     // handed to client; requires acknowledgement
    BATCH_INTO_WELL,     // pumped into the well as a batch before removal
    SCRAP                // disposed; requires reason
}
