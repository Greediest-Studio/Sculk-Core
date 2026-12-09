# Source and asset attribution

Sculk Core was extracted from the existing Arda's Sculks Legacy implementation.
The source and resources are distributed under the GNU Lesser General Public
License version 2.1 supplied in `LICENSE`. Original attribution and license
notices remain applicable.

Arda's Sculks Legacy ports Arda / IxraPlayer's Arda's Sculks. The portal texture
and the terrain settings included here originate from that port. Its original
source snapshot is `f3a0e23e6294d12a940755c2af2b4becade970d6`.

Farmer's Future Delight supplies the runtime world-generation and biome APIs;
its classes and Minecraft resources are not bundled. The corresponding MIT
notice is retained in `licenses/Farmers-Future-Delight-MIT.txt`.
Build wrapper/settings were carried over from the ASL build, which used the
Cleanroom template; its MIT notice is retained in `licenses`.

DeeperAndDarker's OthersideNoiseRouter was consulted for the cavern-template
design (blended 3D terrain, cave cheese noise and vertical envelope slides).
SculkCavernNoise is an independent implementation with its own dimensions and
density tuning using FFD's noise API. No DeeperAndDarker source or assets are
bundled in Core.
