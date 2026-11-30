# Pixel Maid portrait frames

The Virtual view in Character Chat uses the bundled `am_bit.png` and its closed-eye variant `am_bit_blink.png` from the shared Compose drawables. The archived FineArts `am_bit_cute.png` is a style reference.

The blink frame transfers the closed eyelids from a local image edit onto the original portrait. Both frames are 1024 × 1536 RGBA and use the same alpha channel and foot anchor at (455, 1450). Retain the original pixels outside the two eye regions when updating the blink frame.
