-- Chat-Befehle: !pos zeigt deine Position, !licht schaltet "Hell" an oder aus.
befehl("pos", function()
  local s = spieler()
  nachricht("Du bist bei " .. s.x .. ", " .. s.y .. ", " .. s.z .. " (" .. s.richtung .. ")")
end)

befehl("licht", function()
  if hilfe("hell") then
    hilfe_aus("hell")
  else
    hilfe_an("hell")
  end
end)
