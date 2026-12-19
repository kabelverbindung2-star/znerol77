-- Jubelt, wenn du Diamanten bekommst, und zählt mit.
local gesamt = 0

wenn("item_bekommen", function(item, anzahl)
  if item == "diamond" then
    gesamt = gesamt + anzahl
    nachricht("Diamanten! +" .. anzahl .. " (zusammen " .. gesamt .. ")")
    ton(2.0)
  end
end)
