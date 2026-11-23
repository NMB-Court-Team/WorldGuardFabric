package net.astrorbits.worldguard.client.gui

import net.astrorbits.worldguard.network.RegionListS2C

/**
 * 接收区域列表回包的界面。
 *
 * 服务端只会被动回应客户端的 `region_list_request`；界面在命令执行后与定时轮询时发出请求，
 * 回包到达后由本接口把整份快照交给界面重建内容，因此玩家不需要关掉界面再打开。
 */
interface RegionDataListener {
    /** 收到新的区域列表快照。 */
    fun onRegionData(payload: RegionListS2C)
}