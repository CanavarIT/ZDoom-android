/* gdtoa floating point description (replaces the host-run arithchk tool).
   All supported Android ABIs (arm64-v8a, armeabi-v7a) are little-endian IEEE-754. */
#define IEEE_8087
#define Arith_Kind_ASL 1
#define Long int
#define Intcast (int)(long)
#define Double_Align
#ifdef __LP64__
#define X64_bit_pointers
#endif
