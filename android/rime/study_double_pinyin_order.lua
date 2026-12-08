-- SPDX-License-Identifier: GPL-3.0-or-later
local function starts_with_complete_pairs(spans, start, length)
  if spans.count ~= math.ceil(length / 2) then return false end
  for offset = 2, length - 1, 2 do
    if not spans:has_vertex(start + offset) then return false end
  end
  return true
end

return {
  tags_match = function(segment, env)
    return segment.length > 1 and segment:has_tag("abc")
      and env.engine.context.input:sub(segment.start + 1, segment._end):match("^[a-z]+$") ~= nil
  end,

  func = function(input, env)
    local segment_length = env.engine.context.composition:back().length
    local ends_with_initial = segment_length % 2 == 1
    local has_preferred = false
    local partial, fallback = {}, {}
    for cand in input:iter() do
      local start = cand.start
      local length = cand._end - start
      local spans = cand:spans()
      -- Use Rime's actual syllable boundaries, including for learned phrases.
      if length == segment_length and starts_with_complete_pairs(spans, start, length) then
        has_preferred = true
        yield(cand)
      elseif ends_with_initial and length > 0 and length % 2 == 0
          and starts_with_complete_pairs(spans, start, length) then
        partial[#partial + 1] = cand
      else
        fallback[#fallback + 1] = { candidate = cand, initials = spans.count == segment_length }
      end
    end

    for _, cand in ipairs(partial) do yield(cand) end
    if not ends_with_initial or (not has_preferred and #partial == 0) then
      -- Keep Rime's original order when no candidate starts with a complete pair.
      for _, entry in ipairs(fallback) do yield(entry.candidate) end
      return
    end
    for _, entry in ipairs(fallback) do
      if not entry.initials then yield(entry.candidate) end
    end
    for _, entry in ipairs(fallback) do
      if entry.initials then yield(entry.candidate) end
    end
  end,
}
