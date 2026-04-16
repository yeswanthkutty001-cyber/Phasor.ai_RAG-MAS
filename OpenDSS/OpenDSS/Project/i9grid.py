from PIL import Image, ImageDraw, ImageFont

# Load the image
image_path = 'IEEE 9 Bus System Single Line Diagram.png'  # Replace with your image path
image = Image.open(image_path)

# Ensure the image is in RGB mode
if image.mode != 'RGB':
    image = image.convert('RGB')

draw = ImageDraw.Draw(image)

# Define grid parameters
grid_color = (255, 0, 0)  # Red color for the grid lines
line_thickness = 2
grid_size = 50  # Size of each grid cell
text_color = (0, 0, 0)  # Black color for the text
font = ImageFont.load_default()  # Use default font

# Draw vertical lines and number them
for x in range(0, image.width, grid_size):
    draw.line([(x, 0), (x, image.height)], fill=grid_color, width=line_thickness)
    # Place the x-coordinate number at the bottom of the image
    draw.text((x + 5, image.height - 15), str(x // grid_size), fill=text_color, font=font)

# Draw horizontal lines and number them
for y in range(0, image.height, grid_size):
    draw.line([(0, y), (image.width, y)], fill=grid_color, width=line_thickness)
    # Place the y-coordinate number on the left of the image
    draw.text((5, image.height - y - 15), str(y // grid_size), fill=text_color, font=font)

# Save the result
output_image_path = 'image_with_grid_and_numbers_bottom_left.jpg'  # Output image path
image.save(output_image_path)
image.show()  # Display the image with grid
