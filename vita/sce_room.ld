/* Room after the code for vita-elf-create: it puts its own tables (about 3 KB) between the code and the data, and the
 * linker leaves whatever gap the code's size happens to give, up to the next 64 KB. 1.7.2 beta 4's was 2,328 bytes and
 * the build stopped ("Cannot allocate 2888 bytes for SCE data"). Added to the default linker script (CMakeLists.txt). */
SECTIONS
{
    . = . + 0x4000;
}
INSERT AFTER .eh_frame;
