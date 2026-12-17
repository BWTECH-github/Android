/**
 * @copyright Copyright (c) 2026, BW-Tech GmbH
 * @license AGPL-3.0-only
 */
package com.owncloud.android.presentation.spaces.oco

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import androidx.core.view.updateLayoutParams
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import coil.dispose
import coil.load
import com.owncloud.android.R
import com.owncloud.android.databinding.SpacesListItemBinding
import com.owncloud.android.domain.spaces.model.OcoSpace
import com.owncloud.android.extensions.setAccessibilityRole
import com.owncloud.android.presentation.thumbnails.ThumbnailsRequester
import com.owncloud.android.utils.PreferenceUtils

/**
 * Shows every oco space as rounded card: image on top, name and description below.
 * A long press opens the options of the space (pin/unpin).
 */
class OcoSpacesListAdapter(
    private val onSpaceClick: (OcoSpace) -> Unit,
    private val onSpaceLongClick: (OcoSpace) -> Unit,
) : RecyclerView.Adapter<OcoSpacesListAdapter.OcoSpaceViewHolder>() {

    private val spacesList = mutableListOf<OcoSpace>()

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): OcoSpaceViewHolder {
        val binding = SpacesListItemBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        binding.root.filterTouchesWhenObscured = PreferenceUtils.shouldDisallowTouchesWithOtherVisibleWindows(parent.context)
        val horizontalMargin = parent.resources.getDimensionPixelSize(R.dimen.standard_half_margin)
        binding.root.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            marginStart = horizontalMargin
            marginEnd = horizontalMargin
        }
        // The card width depends on the number of columns, so the image height follows the width
        // instead of the fixed spaces_thumbnail_height, which would crop narrow cards too much.
        binding.spacesListItemImage.addOnLayoutChangeListener { view, left, _, right, _, _, _, _, _ ->
            val targetHeight = ((right - left) * IMAGE_HEIGHT_TO_WIDTH_RATIO).toInt()
            if (targetHeight > 0 && view.layoutParams.height != targetHeight) {
                view.post { view.updateLayoutParams { height = targetHeight } }
            }
        }
        return OcoSpaceViewHolder(binding)
    }

    override fun onBindViewHolder(holder: OcoSpaceViewHolder, position: Int) {
        val space = spacesList[position]
        val context = holder.itemView.context
        holder.binding.apply {
            spacesListItemCard.setOnClickListener { onSpaceClick(space) }
            spacesListItemCard.setOnLongClickListener {
                onSpaceLongClick(space)
                true
            }
            spacesListItemCard.setAccessibilityRole(className = Button::class.java)
            spacesListItemDisabledLabel.visibility = View.GONE
            spacesThreeDotMenu.visibility = View.GONE

            spacesListItemPinnedIcon.visibility = if (space.isPinned) View.VISIBLE else View.GONE
            spacesListItemName.text = space.name
            spacesListItemName.contentDescription = context.getString(R.string.content_description_space_name, space.name)
            spacesListItemSubtitle.text = space.description.orEmpty()
            spacesListItemSubtitle.visibility = if (space.description.isNullOrBlank()) View.INVISIBLE else View.VISIBLE
            spacesListItemSubtitle.contentDescription = context.getString(R.string.content_description_space_subtitle, space.description.orEmpty())

            if (space.hasImage) {
                spacesListItemImage.load(
                    ThumbnailsRequester.getImageUriForOcoSpace(space),
                    ThumbnailsRequester.getCoilImageLoader()
                ) {
                    placeholder(R.drawable.oco_space_image_placeholder)
                    error(R.drawable.oco_space_image_placeholder)
                }
            } else {
                spacesListItemImage.dispose()
                spacesListItemImage.setImageResource(R.drawable.oco_space_image_placeholder)
            }
        }
    }

    override fun getItemCount(): Int = spacesList.size

    fun setData(spaces: List<OcoSpace>) {
        val diffResult = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize() = spacesList.size
            override fun getNewListSize() = spaces.size
            override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int) =
                spacesList[oldItemPosition].id == spaces[newItemPosition].id
            override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int) =
                spacesList[oldItemPosition] == spaces[newItemPosition]
        })
        spacesList.clear()
        spacesList.addAll(spaces)
        diffResult.dispatchUpdatesTo(this)
    }

    class OcoSpaceViewHolder(val binding: SpacesListItemBinding) : RecyclerView.ViewHolder(binding.root)

    companion object {
        // Same proportions as the former single-column card (about 300dp wide, 200dp high)
        private const val IMAGE_HEIGHT_TO_WIDTH_RATIO = 2f / 3f
    }
}
