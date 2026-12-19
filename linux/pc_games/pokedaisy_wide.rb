# pokedaisy_wide.rb - EXPAND for Pokemon Essentials games: the field drawn past the game's own 4:3 picture.
# Loaded by the mkxp-z core as a preload script, before the game's own scripts.
#
# Inert as shipped: the Android app writes its copy with ASPECT set (the screen's width over height) while EXPAND is
# on, and leaves it out otherwise. Then:
# - the screen the game asks for (Graphics.resize_screen, or Game.ini's size if it never asks) is made wider by a
#   margin each side, while Graphics.width keeps answering the game's own width, so every layout stays the game's;
# - everything the game puts on the screen is moved right by that margin (viewports, and the sprites and windows
#   that have none), so menus, text boxes and battles sit in the middle as before;
# - the map's own viewports (Spriteset_Map's: tiles, characters, fog, weather, pictures, the screen's tone) alone are
#   opened to the whole width, their contents moved by the same margin, so the player stays in the middle with more of
#   the map round them.
# Everything goes on top of the game's own methods (Essentials' SpriteResizer replaces Viewport#initialize and
# Sprite#x), so the class wrappers wait for the first Graphics.update, when every one of the game's scripts has run.
# Nothing here writes game state.

module PokeDaisyWide
  ASPECT = nil # the app writes the screen's aspect here (16.0 / 9 ...)
  # The game's own native tilemap (Reborn, Rejuvenation, Insurgence) draws a fixed 22 columns of 32 px from up to a
  # tile left of the screen (mkxp-z's tilemap.cpp, viewpW 21): 21 tiles is all it always covers. A wider screen lost
  # its last few pixels on some frames of a step, a flicker at the right edge. Newer Essentials' TilemapRenderer
  # (Infinite Fusion) sizes its own grid and isn't held to it.
  NATIVE_TILEMAP_W = 21 * 32

  @m = 0
  @full_scope = 0
  class << self
    attr_reader :m, :base_w, :base_h, :full_w

    # Graphics.width inside the block: the whole wide screen (a map renderer sizing its tile grid, the game setting its
    # map viewports each frame), not the game's.
    def full_width
      @full_scope += 1
      yield
    ensure
      @full_scope -= 1
    end

    def width_now
      full_now? ? full_w : @base_w
    end

    def full_now?
      @full_scope > 0 && @m > 0
    end

    def on?
      !ASPECT.nil?
    end

    # Essentials' SpriteResizer (Reborn, Rejuvenation, Insurgence) replaces Viewport#initialize and Sprite#x: their rects
    # and x keep the game's own numbers, which the games read back (Reborn's battle opening sets each sprite's ox to its
    # viewport's rect.x), and it writes the real ones through _recteq_SpriteResizer / _xeq_SpriteResizer, adding its
    # screen border ($ResizeOffsetX, which Insurgence sets back to 0 itself). There the margin goes in at those two.
    def resizer?
      ::Viewport.private_method_defined?(:_recteq_SpriteResizer) || ::Viewport.method_defined?(:_recteq_SpriteResizer)
    end

    # The game's own size -> the wide one: @m pixels added each side, the whole width even.
    def size_for(w, h)
      @base_w = w
      @base_h = h
      full = ((h * ASPECT).round / 2) * 2
      full = [full, NATIVE_TILEMAP_W].min unless defined?(::TilemapRenderer)
      @m = full > w ? (full - w) / 2 : 0
      @full_w = w + 2 * @m
    end

    # The first Graphics.update: the game's scripts have all run, so these go on top of its own.
    def install
      return if @installed
      @installed = true
      # Graphics.width on top of a game's own (Insurgence's SpriteResizer defines one), for [full_width].
      ::Graphics.singleton_class.class_eval do
        alias_method :pd_wide_game_width, :width
        def width
          PokeDaisyWide.full_now? ? PokeDaisyWide.full_w : pd_wide_game_width
        end
      end
      if resizer?
        ::Viewport.class_eval do
          alias_method :pd_wide_real_rect=, :_recteq_SpriteResizer
          def _recteq_SpriteResizer(r)
            m = PokeDaisyWide.m
            self.pd_wide_real_rect = m > 0 && !@pd_wide_open ? Rect.new(r.x + m, r.y, r.width, r.height) : r
          end
        end
        ::Sprite.class_eval do
          alias_method :pd_wide_real_x=, :_xeq_SpriteResizer
          def _xeq_SpriteResizer(v)
            self.pd_wide_real_x = viewport || PokeDaisyWide.m <= 0 ? v : v + PokeDaisyWide.m
          end

          alias_method :pd_wide_rinit, :initialize
          def initialize(*a)
            pd_wide_rinit(*a)
            self.x = x if !viewport && PokeDaisyWide.m > 0
          end
        end
        install_window
        return
      end
      ::Viewport.class_eval do
        alias_method :pd_wide_vinit, :initialize
        def initialize(*a)
          m = PokeDaisyWide.m
          if m > 0
            if a.size == 4 then a = [a[0] + m, a[1], a[2], a[3]]
            elsif a.size == 1 && a[0].is_a?(Rect) then a = [Rect.new(a[0].x + m, a[0].y, a[0].width, a[0].height)]
            end
          end
          pd_wide_vinit(*a)
        end
      end
      install_window(::Sprite)
    end

    # The screen's own windows (the native Window; Essentials' SpriteWindow places its own sprites): moved by the margin.
    def install_window(*more)
      ([::Window] + more).each do |k|
        k.class_eval do
          alias_method :pd_raw_x, :x
          alias_method :pd_raw_x=, :x=
          alias_method :pd_wide_init, :initialize
          def initialize(*a)
            pd_wide_init(*a)
            self.pd_raw_x = pd_raw_x + PokeDaisyWide.m if !viewport && PokeDaisyWide.m > 0
          end

          def x
            v = pd_raw_x
            viewport ? v : v - PokeDaisyWide.m
          end

          def x=(v)
            self.pd_raw_x = viewport ? v : v + PokeDaisyWide.m
          end
        end
      end
    end

    # Essentials' LargePlane (fog, panoramas, menu backdrops) is a sprite as wide as Graphics.width at x 0, the
    # plane's picture tiled into it: drawn over the whole wide screen from the left margin, tiled to match.
    def large_plane
      ::LargePlane.class_eval do
        alias_method :pd_wide_lp_refresh, :refresh
        def refresh
          m = PokeDaisyWide.m
          return pd_wide_lp_refresh if m <= 0 || @__sprite.nil? || @__sprite.disposed?
          @__ox = (@__ox || 0) - m
          begin
            PokeDaisyWide.full_width { pd_wide_lp_refresh }
          ensure
            @__ox += m
          end
          @__sprite.x = -m
        end
      end
    end

    # Spriteset_Map is the game's: wrapped once it exists. Older Essentials (Reborn, Rejuvenation, Insurgence) keep
    # the map's viewports per spriteset; newer (Infinite Fusion) in class variables made as its scripts load, before
    # any wrapper here: both are put in place after each of its updates (the games set their rects every frame).
    def map_ready
      return if @map_done || !defined?(::Spriteset_Map)
      @map_done = true
      ::Spriteset_Map.class_eval do
        # Made with Graphics.width the whole screen too: the game's native tilemap fixes how far it draws when it's
        # made, from the viewport it gets (made the game's width, the map stopped short of the right edge).
        alias_method :pd_wide_sinit, :initialize
        def initialize(*a)
          PokeDaisyWide.full_width { pd_wide_sinit(*a) }
          PokeDaisyWide.open_spriteset(self)
        end

        alias_method :pd_wide_update, :update
        def update(*a)
          # Graphics.width the whole screen while it runs: the game sizes the map's viewports from it every frame
          # (left at the game's width, the tilemap was rebuilt at that width each frame) and skips characters it
          # thinks are off the screen.
          r = PokeDaisyWide.full_width { pd_wide_update(*a) }
          PokeDaisyWide.open_spriteset(self)
          r
        end
      end
      tilemap_renderer if defined?(::TilemapRenderer)
      large_plane if defined?(::LargePlane)
    end

    # Newer Essentials draws the map with its own TilemapRenderer: a grid of tile sprites as wide as Graphics.width,
    # from the camera's left tile. Made for the whole wide screen, it is run with the camera a margin further left and
    # its tiles put back by that margin (the map's viewport moves them on by it, as the characters).
    def tilemap_renderer
      ::TilemapRenderer.class_eval do
        alias_method :pd_wide_rinit, :initialize
        def initialize(*a)
          PokeDaisyWide.full_width { pd_wide_rinit(*a) }
        end

        alias_method :pd_wide_rupdate, :update
        def update(*a)
          d = PokeDaisyWide.m * Game_Map::X_SUBPIXELS
          return pd_wide_rupdate(*a) if d <= 0
          maps = ($MapFactory.maps rescue nil) || [$game_map]
          maps = maps.compact.select { |mp| mp.instance_variable_defined?(:@display_x) }
          maps.each { |mp| mp.instance_variable_set(:@display_x, mp.instance_variable_get(:@display_x) - d) }
          begin
            pd_wide_rupdate(*a)
          ensure
            maps.each { |mp| mp.instance_variable_set(:@display_x, mp.instance_variable_get(:@display_x) + d) }
          end
        end

        alias_method :pd_wide_rcoords, :refresh_tile_coordinates
        def refresh_tile_coordinates(tile, *a)
          r = pd_wide_rcoords(tile, *a)
          tile.x -= PokeDaisyWide.m
          r
        end
      end
    end

    # Every viewport a map spriteset has (tiles, weather, pictures, the screen's tone and flash): over the whole width,
    # their contents where the game put them, so a tint or a flash covers the margins too.
    def open_spriteset(ss)
      ss.instance_variables.each do |iv|
        v = ss.instance_variable_get(iv)
        open_map(v) if v.is_a?(Viewport)
      end
      k = ss.class
      k.class_variables.each do |cv|
        v = k.class_variable_get(cv)
        open_map(v) if v.is_a?(Viewport)
      end
    end

    # A map viewport over the whole width, its contents moved by the margin. Games set its rect and ox every
    # frame (Reborn: the rect from Graphics.width, ox from the screen's shake) or never: the game's own ox is the one
    # this didn't set last.
    def open_map(v)
      return if @m <= 0 || v.nil? || v.disposed?
      r = v.rect
      w = @full_w
      if v.respond_to?(:pd_wide_real_rect=)
        # SpriteResizer's viewport: the real rect set straight (the game's own keeps its numbers), and kept so.
        v.instance_variable_set(:@pd_wide_open, true)
        real = v.send(:_rect_ViewportResizer)
        v.pd_wide_real_rect = Rect.new(0, real.y, w, real.height) if real.x != 0 || real.width != w
      else
        v.rect = Rect.new(0, r.y, w, r.height) if r.x != 0 || r.width != w
      end
      own = v.ox
      own = v.instance_variable_get(:@pd_wide_own) if own == v.instance_variable_get(:@pd_wide_set)
      set = own - @m
      v.ox = set
      v.instance_variable_set(:@pd_wide_own, own)
      v.instance_variable_set(:@pd_wide_set, set)
    end
  end
end

if PokeDaisyWide.on?
  module Graphics
    class << self
      alias_method :pd_wide_width, :width
      alias_method :pd_wide_resize, :resize_screen
      alias_method :pd_wide_update, :update
      alias_method :pd_wide_snap, :snap_to_bitmap

      def resize_screen(w, h)
        PokeDaisyWide.size_for(w.to_i, h.to_i)
        pd_wide_resize(PokeDaisyWide.full_w, PokeDaisyWide.base_h)
      end

      # A window resize (Insurgence's Platform script sets the window to the game's size) makes the core send that
      # size as its picture, cropping the wide screen: the wide size is put back after it.
      if method_defined?(:resize_window)
        alias_method :pd_wide_resize_window, :resize_window
        def resize_window(*a)
          r = pd_wide_resize_window(*a)
          pd_wide_resize(PokeDaisyWide.full_w, PokeDaisyWide.base_h) if PokeDaisyWide.m > 0
          r
        end
      end

      def width
        PokeDaisyWide.width_now || pd_wide_width
      end

      def update(*a)
        PokeDaisyWide.install
        PokeDaisyWide.map_ready
        pd_wide_update(*a)
      end

      # The game's own picture, as the game would have it (its transitions put it back at x 0).
      def snap_to_bitmap(*a)
        b = pd_wide_snap(*a)
        m = PokeDaisyWide.m
        return b if m <= 0 || b.width <= PokeDaisyWide.base_w
        c = Bitmap.new(PokeDaisyWide.base_w, b.height)
        c.blt(0, 0, b, Rect.new(m, 0, PokeDaisyWide.base_w, b.height))
        b.dispose
        c
      end
    end
  end

  # A game that never asks for a size keeps Game.ini's: made wide now.
  Graphics.resize_screen(Graphics.pd_wide_width, Graphics.height) unless PokeDaisyWide.base_w
end
