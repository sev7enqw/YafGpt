# apply_program: one to eight ASCII PGM (P2) images, same width and max value.
# The resulting image stacks the negatives vertically.
width = None
rows = []
for name in input_paths:
    tokens = []
    for line in input[name].splitlines():
        tokens.extend(line.split('#')[0].split())
    if len(tokens) < 4 or tokens[0] != 'P2':
        raise ValueError('Expected P2')
    w, h, maximum = [int(x) for x in tokens[1:4]]
    if width is None:
        width, depth = w, maximum
    if w != width or depth != maximum or not 1 <= maximum <= 65535:
        raise ValueError('Incompatible images')
    if w < 1 or h < 1 or w*h != len(tokens)-4:
        raise ValueError('Dimensions')
    for y in range(h):
        line = []
        for x in range(w):
            value = int(tokens[4 + y*w + x])
            if not 0 <= value <= maximum:
                raise ValueError('Invalid sample')
            line.append(str(maximum-value))
        rows.append(' '.join(line))
print('P2')
print(width, len(rows))
print(depth)
print('\n'.join(rows))
