package restaurant_pos.table;

import restaurant_pos.shared.event.DomainEvent;

/**
 * 用餐換桌（卡 16.7，待決 #37；§4.7）：KDS 兩站整板重新載入、列印換桌單。
 * 原桌號換桌後就查不到了，所以事件帶著它；其餘（新桌號、帳單號）由監聽器自己重新讀取。
 */
public record SessionMovedEvent(long sessionId, String fromTableNo) implements DomainEvent {
}
