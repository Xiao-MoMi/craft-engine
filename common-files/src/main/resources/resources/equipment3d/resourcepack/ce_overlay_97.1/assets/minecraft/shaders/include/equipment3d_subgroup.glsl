uint equipment3dBallotBitCount(uvec4 mask) {
    uvec4 bits = mask - ((mask >> 1u) & 0x55555555u);
    bits = (bits & 0x33333333u) + ((bits >> 2u) & 0x33333333u);
    bits = (bits + (bits >> 4u)) & 0x0f0f0f0fu;
    bits = (bits * 0x01010101u) >> 24u;
    return bits.x + bits.y + bits.z + bits.w;
}

int equipment3dFindLSB(uint bits) {
    if (bits == 0u) return -1;
    uint lane = 0u;
    if ((bits & 0xffffu) == 0u) {
        bits >>= 16u;
        lane += 16u;
    }
    if ((bits & 0xffu) == 0u) {
        bits >>= 8u;
        lane += 8u;
    }
    if ((bits & 0xfu) == 0u) {
        bits >>= 4u;
        lane += 4u;
    }
    if ((bits & 0x3u) == 0u) {
        bits >>= 2u;
        lane += 2u;
    }
    return int(lane + ((bits & 1u) == 0u ? 1u : 0u));
}

#define subgroupBallotBitCount equipment3dBallotBitCount
#define findLSB equipment3dFindLSB
