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
      else
        local complete_prefix = length > 0 and length < segment_length and length % 2 == 0
          and starts_with_complete_pairs(spans, start, length)
        if complete_prefix then partial[#partial + 1] = cand end
        fallback[#fallback + 1] = {
          candidate = cand, complete_prefix = complete_prefix, initials = spans.count == segment_length,
        }
      end
    end

    -- If a full match uses two-key syllables, show candidates for its prefixes
    -- before candidates that split those syllables into separate initials.
    local prefer_prefix = has_preferred or ends_with_initial
    if prefer_prefix then
      for _, cand in ipairs(partial) do yield(cand) end
    end
    local defer_initials = ends_with_initial and (has_preferred or #partial > 0)
    for _, entry in ipairs(fallback) do
      if not (prefer_prefix and entry.complete_prefix) and not (defer_initials and entry.initials) then
        yield(entry.candidate)
      end
    end
    if defer_initials then
      for _, entry in ipairs(fallback) do
        if entry.initials then yield(entry.candidate) end
      end
    end
  end,
}
